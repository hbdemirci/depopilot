package com.depopilot.server.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.JwtTokenService;
import com.depopilot.server.simulator.DemoDataService;
import com.depopilot.server.simulator.SimulationClock;
import com.depopilot.server.support.TestDatabase;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Implementation;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonContent;
import org.springframework.test.json.JsonContentAssert;

/**
 * MCP sunucusunu gerçek HTTP üzerinden MCP Java SDK istemcisiyle (Spring AI MCP client'ın kullandığı SDK) test eden
 * sınıfların tabanı. Alt sınıflar aynı Spring context'ini ve demo seed'li veritabanını ({@value #DATABASE}) paylaşır;
 * her sınıf demo verisini sıfırlayarak başlar (onay ve toplama testleri veriyi değiştirir). Demo kullanıcıları
 * (toplayici1, toplayici2 ...) {@value #DEMO_PASSWORD} şifresiyle oluşur. İstemciler gerçek, imzalı JWT ile bağlanır.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("demo")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class McpTestSupport {

    static final String DATABASE = "depopilot_mcp";
    static final String DEMO_PASSWORD = "test-sifre";
    /**
     * Yetkilendirme sunucusunun dış adresi (ör. bir tünel). İsteklerin gittiği {@code localhost:<port>}'tan farklıdır:
     * token'lardaki ve metadata'daki adresin istekten değil ayardan geldiği böylece sınanır.
     */
    static final String PUBLIC_URL = "https://depopilot.test";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.ConnectionInfo db = TestDatabase.database(DATABASE);
        registry.add("spring.datasource.url", db::jdbcUrl);
        registry.add("spring.datasource.username", db::username);
        registry.add("spring.datasource.password", db::password);
        registry.add("depopilot.seed.demo-user-password", () -> DEMO_PASSWORD);
        registry.add("depopilot.oauth.public-url", () -> PUBLIC_URL);
        // Süre dolumu işi testlerde çalışmaz: saat ileri sarılınca testin kendisi karar verir (ApprovalFlowTest).
        registry.add("depopilot.approval.expiry-check-interval", () -> "PT24H");
    }

    @LocalServerPort
    int port;

    @Autowired
    SimulationClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenService tokens;

    @Autowired
    DemoDataService demoData;

    private final List<McpSyncClient> clients = new ArrayList<>();

    @BeforeAll
    void resetDemoData() {
        demoData.reset();
    }

    /** Kullanıcı adına imzalanmış token ile bağlanmış (initialize edilmiş) istemci. */
    McpSyncClient connect(CurrentUser user) {
        return connect(tokens.issue(user).value());
    }

    /** Verilen erişim token'ıyla bağlanmış (initialize edilmiş) istemci. */
    McpSyncClient connect(String token) {
        McpSyncClient client = McpClient.sync(transport(token))
                .clientInfo(new Implementation("depopilot-test", "1.0.0"))
                .requestTimeout(Duration.ofSeconds(30))
                .build();
        clients.add(client);
        client.initialize();
        return client;
    }

    /** {@code token} null ise Authorization başlığı gönderilmez. */
    HttpClientStreamableHttpTransport transport(String token) {
        var builder = HttpClientStreamableHttpTransport.builder("http://localhost:" + port).endpoint("/mcp");
        if (token != null) {
            builder.httpRequestCustomizer((request, method, uri, body, context) ->
                    request.header("Authorization", "Bearer " + token));
        }
        return builder.build();
    }

    @AfterAll
    void disconnectAll() {
        clients.forEach(McpSyncClient::closeGracefully);
    }

    static String call(McpSyncClient client, String tool, Map<String, Object> arguments) {
        CallToolResult result = client.callTool(new CallToolRequest(tool, arguments));
        String text = text(result);
        assertThat(result.isError()).as("%s hata döndü: %s", tool, text).isNotEqualTo(Boolean.TRUE);
        return text;
    }

    static String callError(McpSyncClient client, String tool, Map<String, Object> arguments) {
        CallToolResult result = client.callTool(new CallToolRequest(tool, arguments));
        assertThat(result.isError()).as("%s hata döndürmeliydi", tool).isTrue();
        return text(result);
    }

    static String text(CallToolResult result) {
        assertThat(result.content()).hasSize(1);
        return ((TextContent) result.content().getFirst()).text();
    }

    static JsonContentAssert json(String text) {
        return assertThat(new JsonContent(text));
    }
}
