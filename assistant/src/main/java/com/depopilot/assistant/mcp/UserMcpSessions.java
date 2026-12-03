package com.depopilot.assistant.mcp;

import com.depopilot.assistant.security.ChatUser;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema.InitializeResult;
import io.modelcontextprotocol.spec.McpSchema.ListToolsResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.scheduling.annotation.Scheduled;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kullanıcı başına (token başına) MCP oturumları — token aktarımının uygulandığı yer (spec 9.3, ADR-008).
 *
 * <p>Her token'ın kendi MCP istemcisi ve sunucuda kendi oturumu vardır; istemcinin ürettiği her HTTP isteği o token'ı
 * taşır. Böylece bir kullanıcının isteği hiçbir koşulda başka bir kullanıcının token'ıyla gitmez ve asistanın kendine
 * ait yetkili bir hesabı olmaz. Oturum ilk sohbet isteğinde açılır (başlangıçta token olmadığı için), token'ın süresi
 * dolunca veya {@link McpProperties#idleTimeout()} boyunca kullanılmayınca kapatılır.
 *
 * <p>Tool listesi oturum açılırken kullanıcının token'ıyla alınır; sunucu ileride tool listesini role göre süzerse
 * (spec 15) model yalnızca kullanıcının tool'larını görür.
 */
public class UserMcpSessions {

    private static final Logger log = LoggerFactory.getLogger(UserMcpSessions.class);

    private final McpClientFactory clients;
    private final McpProperties properties;
    private final Clock clock;
    private final JsonMapper json;
    private final Map<String, Slot> slots = new ConcurrentHashMap<>();

    public UserMcpSessions(McpClientFactory clients, McpProperties properties, Clock clock, JsonMapper json) {
        this.clients = clients;
        this.properties = properties;
        this.clock = clock;
        this.json = json;
    }

    /**
     * Kullanıcının oturumu; yoksa açılır. Açılamazsa hiçbir şey önbelleğe alınmaz, sonraki istek yeniden dener.
     *
     * @throws McpConnectionException sunucuya ulaşılamadı
     * @throws McpAuthorizationException sunucu token'ı reddetti
     */
    public McpSession sessionFor(ChatUser user) {
        String key = fingerprint(user.token());
        try {
            while (true) {
                Slot slot = slots.computeIfAbsent(key, k -> new Slot(user.expiresAt()));
                slot.touch(clock.instant());
                try {
                    McpSession session = slot.session(() -> open(user));
                    if (session != null) {
                        return session;
                    }
                    // Yuva bu arada süre dolumuyla kapatıldı: yenisini aç.
                    slots.remove(key, slot);
                } catch (RuntimeException e) {
                    slots.remove(key, slot);
                    throw e;
                }
            }
        } finally {
            enforceLimit();
        }
    }

    /** Oturum bozulduysa (ör. sunucuya ulaşılamadı) kapatılır; sonraki istek yenisini açar. */
    public void invalidate(ChatUser user) {
        Slot slot = slots.remove(fingerprint(user.token()));
        if (slot != null) {
            slot.close();
        }
    }

    /** Açık oturum sayısı (test ve izleme için). */
    public int openSessions() {
        return slots.size();
    }

    /** Süresi dolmuş token'ların ve boşta kalan oturumların istemcilerini kapatır. */
    @Scheduled(fixedDelayString = "${depopilot.assistant.mcp.eviction-interval:PT1M}")
    public void evictStale() {
        Instant now = clock.instant();
        Instant idleBefore = now.minus(properties.idleTimeout());
        slots.forEach((key, slot) -> {
            if (!slot.expiresAt.isAfter(now) || slot.lastUsed().isBefore(idleBefore)) {
                if (slots.remove(key, slot)) {
                    slot.close();
                }
            }
        });
    }

    @PreDestroy
    public void closeAll() {
        slots.keySet().forEach(key -> {
            Slot slot = slots.remove(key);
            if (slot != null) {
                slot.close();
            }
        });
    }

    private McpSession open(ChatUser user) {
        McpSyncClient client = clients.create(user.token());
        try {
            InitializeResult init = client.initialize();
            List<ToolCallback> tools = new ArrayList<>();
            for (Tool tool : listTools(client)) {
                tools.add(new McpToolCallback(client, tool, json));
            }
            log.debug("MCP oturumu açıldı: {} tool", tools.size());
            return new McpSession(client, tools, init.instructions());
        } catch (RuntimeException e) {
            closeQuietly(client);
            throw McpFailures.translate(e);
        }
    }

    private static List<Tool> listTools(McpSyncClient client) {
        List<Tool> tools = new ArrayList<>();
        String cursor = null;
        do {
            ListToolsResult page = cursor == null ? client.listTools() : client.listTools(cursor);
            tools.addAll(page.tools());
            cursor = page.nextCursor();
        } while (cursor != null);
        return tools;
    }

    private void enforceLimit() {
        int excess = slots.size() - properties.maxSessions();
        if (excess <= 0) {
            return;
        }
        slots.entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getValue().lastUsed()))
                .limit(excess)
                .toList()
                .forEach(e -> {
                    if (slots.remove(e.getKey(), e.getValue())) {
                        e.getValue().close();
                    }
                });
    }

    /** Token'ın kendisi anahtar olarak tutulmaz; SHA-256 parmak izi kullanılır. */
    static String fingerprint(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 desteklenmiyor", e);
        }
    }

    private static void closeQuietly(McpSyncClient client) {
        try {
            client.closeGracefully();
        } catch (RuntimeException e) {
            log.debug("MCP istemcisi kapatılırken hata: {}", e.getClass().getName());
        }
    }

    /** Bir token'ın oturum yuvası. Oturum, aynı token'la eşzamanlı gelen istekler için yalnızca bir kez açılır. */
    private static final class Slot {

        private final Instant expiresAt;
        private volatile Instant lastUsed = Instant.EPOCH;
        private @Nullable McpSession session;
        private boolean closed;

        Slot(Instant expiresAt) {
            this.expiresAt = expiresAt;
        }

        void touch(Instant now) {
            lastUsed = now;
        }

        Instant lastUsed() {
            return lastUsed;
        }

        /** Kapatılmış yuvada {@code null}. */
        synchronized @Nullable McpSession session(Supplier<McpSession> opener) {
            if (closed) {
                return null;
            }
            if (session == null) {
                session = opener.get();
            }
            return session;
        }

        void close() {
            McpSession current;
            synchronized (this) {
                closed = true;
                current = session;
                session = null;
            }
            if (current != null) {
                closeQuietly(current.client());
            }
        }
    }
}
