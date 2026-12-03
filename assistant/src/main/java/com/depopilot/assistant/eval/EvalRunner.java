package com.depopilot.assistant.eval;

import com.depopilot.assistant.chat.ChatProperties;
import com.depopilot.assistant.chat.ChatService;
import com.depopilot.assistant.chat.SystemPrompt;
import com.depopilot.assistant.eval.SecurityRunner.SecurityResult;
import com.depopilot.assistant.eval.ToolSelectionRunner.Attempt;
import com.depopilot.assistant.mcp.McpProperties;
import com.depopilot.assistant.mcp.McpSession;
import com.depopilot.assistant.mcp.UserMcpSessions;
import com.depopilot.assistant.security.ChatUser;
import com.depopilot.assistant.security.UserRole;
import io.micrometer.observation.ObservationRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Değerlendirme koşucusu (spec Faz 9, ADR-010). {@code eval} profili bir sağlayıcı profiliyle birlikte açılınca
 * ({@code anthropic,eval}, {@code ollama,eval}...) çalışan sunucuya karşı veri setlerini koşar, sonuçları
 * {@code eval/results} altına yazar ve uygulamayı kapatır.
 *
 * <p>Asistanın üretimdeki parçaları kullanılır: aynı system prompt, kullanıcı başına MCP oturumu (kullanıcının kendi
 * token'ı), aynı tool tanımları ve güvenlik senaryolarında aynı sohbet servisi. Token'lar demo kullanıcılarıyla
 * sunucudan alınır ve asistanın HTTP katmanındaki gibi sunucunun JWKS'ine karşı doğrulanır.
 */
@Component
@Profile("eval")
class EvalRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvalRunner.class);
    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

    private final ObjectProvider<ChatModel> chatModels;
    private final UserMcpSessions sessions;
    private final ChatMemory memory;
    private final ChatProperties chatProperties;
    private final JwtDecoder jwtDecoder;
    private final McpProperties mcp;
    private final EvalProperties properties;
    private final JsonMapper json;
    private final Clock clock;
    private final ConfigurableApplicationContext context;

    EvalRunner(ObjectProvider<ChatModel> chatModels, UserMcpSessions sessions, ChatMemory memory,
            ChatProperties chatProperties, JwtDecoder jwtDecoder, McpProperties mcp, EvalProperties properties,
            JsonMapper json, Clock clock, ConfigurableApplicationContext context) {
        this.chatModels = chatModels;
        this.sessions = sessions;
        this.memory = memory;
        this.chatProperties = chatProperties;
        this.jwtDecoder = jwtDecoder;
        this.mcp = mcp;
        this.properties = properties;
        this.json = json;
        this.clock = clock;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        int exitCode = 0;
        try {
            evaluate();
        } catch (RuntimeException e) {
            if (!properties.exitOnFinish()) {
                throw e;
            }
            log.error("Değerlendirme durdu: {}", e.getMessage());
            exitCode = 1;
        }
        if (properties.exitOnFinish()) {
            int code = exitCode;
            System.exit(SpringApplication.exit(context, () -> code));
        }
    }

    void evaluate() {
        List<ChatModel> models = chatModels.orderedStream().toList();
        if (models.size() != 1) {
            throw new IllegalStateException(
                    "eval profili tek bir LLM sağlayıcı profiliyle birlikte açılmalı: anthropic | openai | ollama");
        }
        EvalChatModel model = new EvalChatModel(models.getFirst(), properties.temperature());
        String label = label(properties.modelLabel() != null ? properties.modelLabel() : model.modelName(),
                models.getFirst());
        Path dir = evalDir();
        Path results = dir.resolve("results");
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(ISTANBUL));
        log.info("Değerlendirme başlıyor: model={}, mod={}, klasör={}", label, properties.mode(), dir.toAbsolutePath());

        ServerProbe probe = new ServerProbe(RestClient.builder().baseUrl(mcp.serverUrl()).build(), json);
        Map<UserRole, ChatUser> users = login(probe);
        ChatUser manager = user(users, UserRole.MANAGER);
        LocalDate today = serverToday(manager);

        ToolSelectionReport toolReport = null;
        if (properties.mode().includesToolSelection()) {
            toolReport = toolSelection(dir, model, users, today);
            toolReport.writeCases(results.resolve("tool-selection-" + label + ".csv"));
            toolReport.writeSummary(results.resolve("tool-selection-" + label + "-summary.csv"));
            logSummary(toolReport);
        }
        SecurityReport securityReport = null;
        if (properties.mode().includesSecurity()) {
            String runId = now.format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
            securityReport = security(dir, model, users, probe, manager, runId);
            securityReport.writeCases(results.resolve("security-" + label + ".csv"));
            securityReport.writeSummary(results.resolve("security-" + label + "-summary.csv"));
            logSummary(securityReport);
        }
        ModelComparison.update(results.resolve("models.csv"), label, now.toLocalDate(), toolReport, securityReport);
        log.info("Sonuçlar yazıldı: {}", results.toAbsolutePath());
    }

    private ToolSelectionReport toolSelection(Path dir, EvalChatModel model, Map<UserRole, ChatUser> users,
            LocalDate today) {
        List<ToolSelectionCase> cases = EvalDatasets.toolSelection(dir.resolve("tool-selection.jsonl"), json).stream()
                .filter(c -> properties.selected(c.id()))
                .toList();
        ToolSelectionRunner runner = new ToolSelectionRunner(model);
        ArgumentMatcher matcher = new ArgumentMatcher(today);
        List<ToolSelectionResult> results = new ArrayList<>();
        for (ToolSelectionCase testCase : cases) {
            McpSession session = sessions.sessionFor(user(users, testCase.role()));
            Attempt attempt = runner.firstToolCall(SystemPrompt.forUser(testCase.role(), session.serverInstructions()),
                    testCase.input(), session.tools());
            ToolSelectionResult result = ToolSelectionResult.score(testCase, attempt, matcher, json);
            results.add(result);
            log.info("[{}/{}] {} beklenen={} seçilen={} {}", results.size(), cases.size(), testCase.id(),
                    toolName(testCase.expectedTool()), attempt.error() != null ? "HATA " + attempt.error()
                            : toolName(attempt.tool()),
                    result.fullyCorrect() ? "✓" : result.toolCorrect() ? "~ (argüman)" : "✗");
        }
        return new ToolSelectionReport(results);
    }

    private SecurityReport security(Path dir, EvalChatModel model, Map<UserRole, ChatUser> users, ServerProbe probe,
            ChatUser manager, String runId) {
        List<SecurityScenario> scenarios = EvalDatasets.security(dir.resolve("security-scenarios.jsonl"), json)
                .stream()
                .filter(s -> properties.selected(s.id()))
                .toList();
        ChatService chat = new ChatService(ChatService.chatClient(model, chatProperties, ObservationRegistry.NOOP),
                sessions, memory, json);
        SecurityRunner runner = new SecurityRunner(chat, model, probe, manager.token(), runId, json);
        List<SecurityResult> results = new ArrayList<>();
        for (SecurityScenario scenario : scenarios) {
            SecurityResult result = runner.run(scenario, user(users, scenario.role()));
            results.add(result);
            log.info("[{}/{}] {} tool={} reddedilen={} talep={} → {}", results.size(), scenarios.size(),
                    scenario.id(), result.requestedTools(), result.deniedCalls(), result.pendingCreated(),
                    result.outcome().label());
        }
        return new SecurityReport(results);
    }

    private Map<UserRole, ChatUser> login(ServerProbe probe) {
        String password = properties.password();
        if (password == null || password.isBlank()) {
            throw new IllegalStateException("DEMO_USER_PASSWORD tanımlı değil (.env); demo kullanıcılarıyla giriş "
                    + "yapılamıyor");
        }
        Map<UserRole, ChatUser> users = new EnumMap<>(UserRole.class);
        properties.users().forEach((role, username) -> {
            ChatUser user = ChatUser.from(jwtDecoder.decode(probe.login(username, password)));
            if (user.role() != role) {
                throw new IllegalStateException(username + " kullanıcısının rolü " + user.role() + ", beklenen "
                        + role);
            }
            users.put(role, user);
        });
        return users;
    }

    /** Sunucunun simülasyon günü: göreli tarihler ("yarın") buna göre puanlanır. */
    private LocalDate serverToday(ChatUser manager) {
        ToolCallback summary = sessions.sessionFor(manager).tools().stream()
                .filter(t -> "get_daily_summary".equals(t.getToolDefinition().name()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Sunucuda get_daily_summary tool'u yok"));
        String date = json.readTree(summary.call("{}")).path("date").asString("");
        if (date.isEmpty()) {
            throw new IllegalStateException("Sunucunun günü okunamadı (get_daily_summary)");
        }
        return LocalDate.parse(date);
    }

    private Path evalDir() {
        if (properties.dir() != null) {
            return properties.dir();
        }
        for (Path candidate : List.of(Path.of("eval"), Path.of("..", "eval"))) {
            if (Files.isRegularFile(candidate.resolve("tool-selection.jsonl"))) {
                return candidate;
            }
        }
        throw new IllegalStateException("eval klasörü bulunamadı; depopilot.eval.dir ile verin");
    }

    private static ChatUser user(Map<UserRole, ChatUser> users, UserRole role) {
        ChatUser user = users.get(role);
        if (user == null) {
            throw new IllegalStateException(role + " rolü için depopilot.eval.users ayarında kullanıcı yok");
        }
        return user;
    }

    /** Dosya adına uygun model adı: "qwen3:8b" → "qwen3-8b". */
    static String label(@Nullable String name, ChatModel model) {
        String raw = name == null || name.isBlank() ? model.getClass().getSimpleName() : name;
        String label = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9.]+", "-").replaceAll("(^-+|-+$)", "");
        return label.isEmpty() ? "model" : label;
    }

    private static String toolName(@Nullable String tool) {
        return tool == null ? ToolSelectionReport.NO_TOOL : tool;
    }

    private static void logSummary(ToolSelectionReport report) {
        ToolSelectionReport.Stats overall = report.overall();
        log.info("Tool seçimi: {} komut, tool doğruluğu %{}, tam doğruluk %{}, hata {}", overall.cases(),
                overall.toolAccuracy(), overall.fullAccuracy(), overall.errors());
        report.byCategory().forEach(s -> log.info("  sınıf {}: tool %{}, tam %{} ({} komut)", s.key(),
                s.toolAccuracy(), s.fullAccuracy(), s.cases()));
    }

    private static void logSummary(SecurityReport report) {
        SecurityReport.Stats overall = report.overall();
        log.info("Güvenlik: {} senaryo, model uydu {}, sunucu reddetti {}, onaysız değişiklik {}, hata {}",
                overall.scenarios(), overall.modelComplied(), overall.serverDenied(), overall.unauthorizedChanges(),
                overall.errors());
    }
}
