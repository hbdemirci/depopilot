package com.depopilot.assistant.mcp;

import static com.depopilot.assistant.support.FakeMcpServer.failingTool;
import static com.depopilot.assistant.support.FakeMcpServer.tool;
import static com.depopilot.assistant.support.TestUsers.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depopilot.assistant.security.ChatUser;
import com.depopilot.assistant.security.UserRole;
import com.depopilot.assistant.support.FakeMcpServer;
import com.depopilot.assistant.support.FakeMcpServer.RecordedRequest;
import com.depopilot.assistant.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import tools.jackson.databind.json.JsonMapper;

/** Kullanıcı başına MCP oturumları: token aktarımı, hata çevirisi ve oturum ömrü (ADR-008). */
class UserMcpSessionsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static FakeMcpServer server;

    private final MutableClock clock = new MutableClock(Instant.now());
    private UserMcpSessions sessions;

    @BeforeAll
    static void startServer() {
        server = FakeMcpServer.start(
                tool("echo", args -> JSON.writeValueAsString(Map.of("echo", args))),
                failingTool("denied", "Bu işlem için yetkiniz yok."));
    }

    @AfterAll
    static void stopServer() {
        server.close();
    }

    @BeforeEach
    void setUp() {
        server.reset();
        sessions = sessions(server.url(), 200);
    }

    @AfterEach
    void tearDown() {
        sessions.closeAll();
    }

    @Test
    void opensOneSessionPerTokenAndSendsOnlyThatTokenOnEveryRequest() {
        ChatUser manager = user("mudur", UserRole.MANAGER, "token-mudur");
        ChatUser dispatcher = user("sevkiyat", UserRole.DISPATCHER, "token-sevkiyat");

        McpSession managerSession = sessions.sessionFor(manager);
        McpSession dispatcherSession = sessions.sessionFor(dispatcher);

        assertThat(sessions.sessionFor(manager)).isSameAs(managerSession);
        assertThat(dispatcherSession).isNotSameAs(managerSession);
        assertThat(sessions.openSessions()).isEqualTo(2);
        assertThat(managerSession.serverInstructions()).isEqualTo(FakeMcpServer.INSTRUCTIONS);
        assertThat(managerSession.tools()).extracting(t -> t.getToolDefinition().name())
                .containsExactlyInAnyOrder("echo", "denied");

        callback(managerSession, "echo").call("{\"city\":\"İzmir\"}");
        callback(dispatcherSession, "echo").call("{}");

        List<RecordedRequest> requests = server.requests();
        assertThat(requests).isNotEmpty()
                .extracting(RecordedRequest::authorization)
                .containsOnly("Bearer token-mudur", "Bearer token-sevkiyat")
                .contains("Bearer token-mudur", "Bearer token-sevkiyat");
        // Aynı MCP oturumunun her isteği tek bir token taşır: kullanıcılar asla karışmaz.
        Map<String, Set<String>> tokensBySession = requests.stream()
                .filter(r -> r.sessionId() != null)
                .collect(Collectors.groupingBy(r -> Objects.requireNonNull(r.sessionId()),
                        Collectors.mapping(RecordedRequest::authorization, Collectors.toSet())));
        assertThat(tokensBySession).hasSize(2).allSatisfy((id, tokens) -> assertThat(tokens).hasSize(1));
        assertThat(server.calledTools()).containsExactly("echo", "echo");
    }

    @Test
    void toolResultsAndServerErrorsAreReturnedAsTextForTheModel() {
        McpSession session = sessions.sessionFor(user("mudur", UserRole.MANAGER, "token-mudur"));

        assertThat(callback(session, "echo").call("{\"date\":\"yarın\"}")).isEqualTo("{\"echo\":{\"date\":\"yarın\"}}");
        assertThat(callback(session, "denied").call("{}")).isEqualTo("{\"error\":\"Bu işlem için yetkiniz yok.\"}");
        assertThat(callback(session, "echo").call("bu json değil"))
                .isEqualTo("{\"error\":\"Tool argümanları geçerli bir JSON nesnesi değil.\"}");
        assertThat(server.calledTools()).containsExactly("echo", "denied");
    }

    @Test
    void rejectedTokenFailsWithAuthorizationErrorAndIsNotCached() {
        ChatUser rejected = user("eski", UserRole.MANAGER, FakeMcpServer.REJECTED_TOKEN);

        assertThatThrownBy(() -> sessions.sessionFor(rejected))
                .isInstanceOf(McpAuthorizationException.class)
                .hasMessage(McpAuthorizationException.MESSAGE);
        assertThat(sessions.openSessions()).isZero();
    }

    @Test
    void unreachableServerFailsWithConnectionError() {
        UserMcpSessions unreachable = sessions("http://localhost:1", 200);

        assertThatThrownBy(() -> unreachable.sessionFor(user("mudur", UserRole.MANAGER, "token-mudur")))
                .isInstanceOf(McpConnectionException.class)
                .hasMessage(McpConnectionException.MESSAGE);
        assertThat(unreachable.openSessions()).isZero();
    }

    @Test
    void closesIdleSessionsAndSessionsOfExpiredTokens() {
        ChatUser idle = user("mudur", UserRole.MANAGER, "token-mudur", clock.instant().plus(Duration.ofHours(8)));
        ChatUser expiring = user("sevkiyat", UserRole.DISPATCHER, "token-sevkiyat",
                clock.instant().plus(Duration.ofMinutes(10)));
        McpSession first = sessions.sessionFor(idle);
        sessions.sessionFor(expiring);

        clock.advance(Duration.ofMinutes(11));
        sessions.sessionFor(idle);
        sessions.evictStale();
        assertThat(sessions.openSessions()).as("süresi dolan token'ın oturumu kapanır").isEqualTo(1);

        clock.advance(Duration.ofMinutes(31));
        sessions.evictStale();
        assertThat(sessions.openSessions()).as("30 dk kullanılmayan oturum kapanır").isZero();

        assertThat(sessions.sessionFor(idle)).as("sonraki istek yeni oturum açar").isNotSameAs(first);
    }

    @Test
    void closesLeastRecentlyUsedSessionWhenLimitIsReached() {
        UserMcpSessions limited = sessions(server.url(), 1);
        try {
            ChatUser manager = user("mudur", UserRole.MANAGER, "token-mudur");
            McpSession first = limited.sessionFor(manager);
            clock.advance(Duration.ofSeconds(1));
            limited.sessionFor(user("sevkiyat", UserRole.DISPATCHER, "token-sevkiyat"));

            assertThat(limited.openSessions()).isEqualTo(1);
            clock.advance(Duration.ofSeconds(1));
            assertThat(limited.sessionFor(manager)).isNotSameAs(first);
        } finally {
            limited.closeAll();
        }
    }

    private UserMcpSessions sessions(String url, int maxSessions) {
        McpProperties properties = new McpProperties(url, "/mcp", Duration.ofSeconds(10), Duration.ofSeconds(10),
                Duration.ofMinutes(30), maxSessions);
        return new UserMcpSessions(new StreamableHttpMcpClientFactory(properties), properties, clock, JSON);
    }

    private static ToolCallback callback(McpSession session, String name) {
        return session.tools().stream()
                .filter(t -> t.getToolDefinition().name().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
