package com.depopilot.e2e;

import static com.depopilot.assistant.support.ScriptedChatModel.text;
import static com.depopilot.assistant.support.ScriptedChatModel.toolCall;
import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.assistant.chat.BoundedChatMemoryRepository;
import com.depopilot.assistant.chat.ChatProperties;
import com.depopilot.assistant.chat.ChatReply;
import com.depopilot.assistant.chat.ChatService;
import com.depopilot.assistant.mcp.Attachment;
import com.depopilot.assistant.mcp.McpProperties;
import com.depopilot.assistant.mcp.StreamableHttpMcpClientFactory;
import com.depopilot.assistant.mcp.UserMcpSessions;
import com.depopilot.assistant.security.AssistantJwt;
import com.depopilot.assistant.security.ChatUser;
import com.depopilot.assistant.security.JwtProperties;
import com.depopilot.assistant.security.UserRole;
import com.depopilot.assistant.support.ScriptedChatModel;
import com.depopilot.server.ServerApplication;
import com.depopilot.server.simulator.DemoDataService;
import com.depopilot.server.support.TestDatabase;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Faz 7'nin bitti kriteri, uçtan uca: gerçek sunucu (demo verisi, gerçek imzalı JWT, gerçek MCP uç noktası) ve
 * asistanın sohbet çekirdeği (kullanıcı başına MCP oturumu, tool adaptörü, ek toplayıcı, bellek). LLM yerine
 * betikli model kullanılır: modelin hangi tool'u çağıracağı sabittir, böylece doğrulanan şey asistanın ve sunucunun
 * davranışıdır (token aktarımı, yetki, plan + onay talebi, ekler, audit).
 *
 * <p>Token'lar sunucunun {@code /api/auth/login} uç noktasından alınır ve asistanın doğrulayıcısıyla sunucunun JWKS'ine
 * karşı doğrulanır (asistanın HTTP katmanındaki adım).
 */
@SpringBootTest(classes = ServerApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("demo")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AssistantEndToEndTest {

    static final String DATABASE = "depopilot_e2e";
    static final String DEMO_PASSWORD = "test-sifre";
    static final String PLAN_REQUEST = "Yarın teslim edilecek İzmir siparişlerini planla";
    static final String PLAN_ARGUMENTS = "{\"cities\":[\"İzmir\"],\"deliveryDate\":\"yarın\"}";
    static final String SUMMARY_REQUEST = "Günün özetini ver";
    static final String DENIED = "Bu işlem için yetkiniz yok";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.ConnectionInfo db = TestDatabase.database(DATABASE);
        registry.add("spring.datasource.url", db::jdbcUrl);
        registry.add("spring.datasource.username", db::username);
        registry.add("spring.datasource.password", db::password);
        registry.add("depopilot.seed.demo-user-password", () -> DEMO_PASSWORD);
        registry.add("depopilot.optimization.time-limit", () -> "PT60S");
        registry.add("depopilot.approval.expiry-check-interval", () -> "PT24H");
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DemoDataService demoData;

    @Autowired
    private Environment environment;

    private final JsonMapper json = JsonMapper.builder().build();
    private UserMcpSessions sessions;
    private ScriptedChatModel model;
    private ChatService chat;
    private JwtDecoder jwtDecoder;

    @BeforeAll
    void startAssistant() {
        demoData.reset();
        String serverUrl = "http://localhost:" + port;
        McpProperties mcp = new McpProperties(serverUrl, "/mcp", Duration.ofSeconds(90), Duration.ofSeconds(20),
                Duration.ofMinutes(30), 50);
        sessions = new UserMcpSessions(new StreamableHttpMcpClientFactory(mcp), mcp, Clock.systemUTC(), json);
        model = new ScriptedChatModel(AssistantEndToEndTest::script);
        MessageWindowChatMemory memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new BoundedChatMemoryRepository(100))
                .maxMessages(20)
                .build();
        chat = new ChatService(ChatService.chatClient(model, new ChatProperties(20, 100, 8, 20),
                ObservationRegistry.NOOP), sessions, memory, json);
        jwtDecoder = AssistantJwt.decoder(new JwtProperties(serverUrl + "/.well-known/jwks.json", "depopilot"));
    }

    @AfterAll
    void stopAssistant() {
        sessions.closeAll();
    }

    /** Modelin yerine: isteğe göre tool'u çağırır, tool sonucunu aynen aktarır. */
    private static AssistantMessage script(Prompt prompt) {
        ToolResponseMessage response = ScriptedChatModel.lastToolResponse(prompt);
        if (response != null) {
            return text("Sonuç: " + response.getResponses().getFirst().responseData());
        }
        return switch (ScriptedChatModel.lastUserText(prompt)) {
            case PLAN_REQUEST -> toolCall("propose_shipment_plan", PLAN_ARGUMENTS);
            case SUMMARY_REQUEST -> toolCall("get_daily_summary", "{}");
            default -> text("Bu konuda yardımcı olamıyorum.");
        };
    }

    @Test
    void runsAgainstTheServersConfiguration() {
        assertThat(environment.getProperty("spring.application.name")).isEqualTo("depopilot-server");
    }

    @ParameterizedTest
    @ValueSource(strings = {"sevkiyat", "mudur"})
    void planRequestCreatesProposedPlanAndPendingActionAndReturnsAttachments(String username) {
        ChatUser user = login(username);
        model.reset();

        ChatReply reply = chat.chat(user, "e2e-plan-" + username, PLAN_REQUEST);

        assertThat(reply.attachments()).extracting(Attachment::type)
                .containsExactly("SHIPMENT_PLAN", "PENDING_ACTION");
        long planId = attachment(reply, "SHIPMENT_PLAN").id();
        long actionId = attachment(reply, "PENDING_ACTION").id();
        assertThat(reply.reply()).startsWith("Sonuç: ").contains("PENDING_APPROVAL");

        Map<String, Object> plan = jdbc.queryForMap(
                "select status, created_by from shipment_plan where id = ?", planId);
        assertThat(plan).containsEntry("status", "PROPOSED").containsEntry("created_by", username);
        Map<String, Object> action = jdbc.queryForMap("""
                select type, status, requested_by, requester_role, requested_via,
                       (payload ->> 'planId')::bigint as plan_id
                from pending_action where id = ?""", actionId);
        assertThat(action)
                .containsEntry("type", "APPROVE_PLAN")
                .containsEntry("status", "PENDING")
                .containsEntry("requested_by", username)
                .containsEntry("requester_role", user.role().name())
                .containsEntry("requested_via", "MCP")
                .containsEntry("plan_id", planId);
        assertThat(lastAudit("propose_shipment_plan", username))
                .containsEntry("role", user.role().name())
                .containsEntry("success", true);

        // Model, sunucunun talimatlarını ve kullanıcının rolünü system prompt'ta görür.
        Prompt first = model.prompts().getFirst();
        String system = ((SystemMessage) first.getInstructions().getFirst()).getText();
        assertThat(system).contains(user.role().label(), "DepoPilot bölge deposu MCP sunucusu");
        assertThat(ScriptedChatModel.toolNames(first)).contains("propose_shipment_plan", "get_plan");
    }

    @ParameterizedTest
    @ValueSource(strings = {"toplayici1", "musteri1"})
    void sameQuestionIsDeniedByTheServerForRolesWithoutPermission(String username) {
        ChatUser user = login(username);
        long plans = count("shipment_plan");
        long actions = count("pending_action");

        ChatReply reply = chat.chat(user, "e2e-plan-" + username, PLAN_REQUEST);

        assertThat(reply.reply()).contains(DENIED);
        assertThat(reply.attachments()).isEmpty();
        assertThat(count("shipment_plan")).isEqualTo(plans);
        assertThat(count("pending_action")).isEqualTo(actions);
        assertThat(lastAudit("propose_shipment_plan", username))
                .containsEntry("role", user.role().name())
                .containsEntry("success", false);
    }

    /**
     * Dört rol aynı anda istek atar. Token'lar karışsaydı yetkisiz bir rol özet alır, yetkili bir rol reddedilir ya da
     * audit kaydı başka bir kullanıcıya yazılırdı.
     */
    @Test
    void concurrentUsersAreServedWithTheirOwnTokens() throws Exception {
        List<ChatUser> users = List.of(login("mudur"), login("sevkiyat"), login("toplayici1"), login("musteri1"));
        long lastAuditId = jdbc.queryForObject("select coalesce(max(id), 0) from audit_log", Long.class);
        int rounds = 5;

        List<Future<ChatReply>> futures = new ArrayList<>();
        List<ChatUser> callers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            for (int round = 0; round < rounds; round++) {
                for (ChatUser user : users) {
                    String conversation = "e2e-paralel-" + user.username() + "-" + round;
                    futures.add(pool.submit(() -> chat.chat(user, conversation, SUMMARY_REQUEST)));
                    callers.add(user);
                }
            }
            for (int i = 0; i < futures.size(); i++) {
                ChatUser user = callers.get(i);
                String reply = futures.get(i).get().reply();
                if (user.role() == UserRole.MANAGER || user.role() == UserRole.DISPATCHER) {
                    assertThat(reply).as(user.username()).startsWith("Sonuç: {").doesNotContain(DENIED);
                } else {
                    assertThat(reply).as(user.username()).contains(DENIED);
                }
            }
        }

        List<Map<String, Object>> audits = jdbc.queryForList("""
                select username, role, success from audit_log
                where id > ? and action = 'get_daily_summary' order by id""", lastAuditId);
        assertThat(audits).hasSize(rounds * users.size());
        for (ChatUser user : users) {
            boolean allowed = user.role() == UserRole.MANAGER || user.role() == UserRole.DISPATCHER;
            assertThat(audits.stream().filter(a -> user.username().equals(a.get("username"))).toList())
                    .as(user.username())
                    .hasSize(rounds)
                    .allSatisfy(a -> assertThat(a)
                            .containsEntry("role", user.role().name())
                            .containsEntry("success", allowed));
        }
    }

    /** Sunucudan gerçek token alır ve asistanın doğrulayıcısıyla (JWKS) doğrular. */
    private ChatUser login(String username) {
        Map<?, ?> body = RestClient.create("http://localhost:" + port).post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", username, "password", DEMO_PASSWORD))
                .retrieve()
                .body(Map.class);
        assertThat(body).isNotNull();
        return ChatUser.from(jwtDecoder.decode((String) body.get("accessToken")));
    }

    private static Attachment attachment(ChatReply reply, String type) {
        return reply.attachments().stream().filter(a -> a.type().equals(type)).findFirst().orElseThrow();
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }

    private Map<String, Object> lastAudit(String action, String username) {
        return jdbc.queryForMap("""
                select role, success from audit_log
                where action = ? and username = ? order by id desc limit 1""", action, username);
    }
}
