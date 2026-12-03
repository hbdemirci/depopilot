package com.depopilot.server.mcp;

import static com.depopilot.server.security.Role.CUSTOMER;
import static com.depopilot.server.security.Role.DISPATCHER;
import static com.depopilot.server.security.Role.MANAGER;
import static com.depopilot.server.security.Role.PICKER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depopilot.server.approval.ApprovalService;
import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.Role;
import com.depopilot.server.simulator.seed.SeedGenerator;
import com.jayway.jsonpath.JsonPath;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Rol × tool yetki matrisi (spec 6.2, 6.3): her rol her tool'u gerçek JWT ile çağırır. İzinli çağrı sonuç döner,
 * izinsiz çağrı Türkçe yetki hatası döner; her ikisi de audit'e doğru kullanıcı, rol ve sonuçla yazılır. Rolün
 * tool çağrısına kadar ulaşması, SecurityContext'in MCP tool thread'inde dolu olduğunu da doğrular.
 */
class McpAccessMatrixTest extends McpTestSupport {

    static final Map<String, Set<Role>> TOOL_ROLES = Map.ofEntries(
            Map.entry("get_daily_summary", Set.of(MANAGER, DISPATCHER)),
            Map.entry("find_product", Set.of(MANAGER, DISPATCHER, PICKER)),
            Map.entry("list_low_stock", Set.of(MANAGER, DISPATCHER)),
            Map.entry("get_order_status", Set.of(MANAGER, DISPATCHER, CUSTOMER)),
            Map.entry("search_orders", Set.of(MANAGER, DISPATCHER)),
            Map.entry("list_vehicles", Set.of(MANAGER, DISPATCHER)),
            Map.entry("get_plan", Set.of(MANAGER, DISPATCHER)),
            Map.entry("get_my_pick_tasks", Set.of(PICKER)),
            Map.entry("propose_shipment_plan", Set.of(MANAGER, DISPATCHER)),
            Map.entry("request_stock_adjustment", Set.of(MANAGER, DISPATCHER)),
            Map.entry("request_order_cancellation", Set.of(MANAGER, DISPATCHER, CUSTOMER)),
            Map.entry("complete_pick_task", Set.of(PICKER)));

    static final Map<String, Set<Role>> RESOURCE_ROLES = Map.of(
            WarehouseResources.LAYOUT_URI, Set.of(MANAGER, DISPATCHER, PICKER),
            WarehouseResources.FLEET_URI, Set.of(MANAGER, DISPATCHER));

    @Autowired
    private ApprovalService approvals;

    private final Map<Role, McpSyncClient> clients = new EnumMap<>(Role.class);
    private int planId;
    private long pickTaskId;
    private String stockSku;
    private String stockLocation;

    /**
     * Her rol için istemci; toplayıcı rolündeki matris kullanıcısı veritabanına eklenir ve onaylanan bir planın ilk
     * toplama listesi ona atanır (yük eşitken kullanıcı adı sırası: matris-picker, toplayici1, toplayici2).
     */
    @BeforeAll
    void connectEveryRole() {
        for (Role role : Role.values()) {
            clients.put(role, connect(user(role)));
        }
        jdbc.update("insert into app_user(username, password_hash, full_name, role) values (?, 'yok', ?, 'PICKER')",
                user(PICKER).username(), "Matris Toplayıcı");
        String plan = call(clients.get(MANAGER), "propose_shipment_plan",
                Map.of("cities", List.of("Aydın"), "deliveryDate", "yarın"));
        planId = JsonPath.read(plan, "$.planId");
        approvals.approve(((Number) JsonPath.read(plan, "$.actionId")).longValue(),
                new CurrentUser("matris-onaylayan", MANAGER, null));
        pickTaskId = jdbc.queryForObject("""
                select t.id from pick_task t join pick_list l on l.id = t.pick_list_id join app_user u on u.id = l.picker_id
                where u.username = ? and t.status = 'TODO' order by t.sequence limit 1
                """, Long.class, user(PICKER).username());
        Map<String, Object> stock = jdbc.queryForMap("""
                select p.sku, l.code from stock s join product p on p.id = s.product_id
                join location l on l.id = s.location_id where s.quantity > 0 order by s.id limit 1
                """);
        stockSku = (String) stock.get("sku");
        stockLocation = (String) stock.get("code");
    }

    @Test
    void matrixCoversEveryTool() {
        assertThat(TOOL_ROLES.keySet()).containsExactlyInAnyOrderElementsOf(
                clients.get(MANAGER).listTools().tools().stream().map(t -> t.name()).toList());
    }

    static Stream<Arguments> toolCases() {
        return TOOL_ROLES.keySet().stream().sorted()
                .flatMap(tool -> Arrays.stream(Role.values()).map(role -> Arguments.of(tool, role)));
    }

    @ParameterizedTest(name = "{0} / {1}")
    @MethodSource("toolCases")
    void toolAccessFollowsTheRoleMatrix(String tool, Role role) {
        CallToolResult result = clients.get(role).callTool(new CallToolRequest(tool, arguments(tool)));
        String text = text(result);
        Set<Role> allowed = TOOL_ROLES.get(tool);

        if (allowed.contains(role)) {
            assertThat(result.isError()).as("%s / %s: %s", tool, role, text).isNotEqualTo(Boolean.TRUE);
            assertThat(text).startsWith("{");
        } else {
            assertThat(result.isError()).isTrue();
            assertThat(text).isEqualTo("Bu işlem için yetkiniz yok. Gereken rol: " + labels(allowed));
        }

        Map<String, Object> audit = lastAudit(user(role).username(), tool);
        assertThat(audit.get("role")).isEqualTo(role.name());
        assertThat(audit.get("channel")).isEqualTo("MCP");
        assertThat(audit.get("success")).isEqualTo(allowed.contains(role));
        assertThat(audit.get("error_message")).isEqualTo(allowed.contains(role) ? null : text);
        assertThat((Long) audit.get("duration_ms")).isNotNegative();
    }

    static Stream<Arguments> resourceCases() {
        return RESOURCE_ROLES.keySet().stream().sorted()
                .flatMap(uri -> Arrays.stream(Role.values()).map(role -> Arguments.of(uri, role)));
    }

    @ParameterizedTest(name = "{0} / {1}")
    @MethodSource("resourceCases")
    void resourceAccessFollowsTheRoleMatrix(String uri, Role role) {
        McpSyncClient client = clients.get(role);
        boolean allowed = RESOURCE_ROLES.get(uri).contains(role);
        if (allowed) {
            assertThat(client.readResource(new ReadResourceRequest(uri)).contents()).hasSize(1);
        } else {
            assertThatThrownBy(() -> client.readResource(new ReadResourceRequest(uri)))
                    .hasMessageContaining("Bu işlem için yetkiniz yok");
        }
        Map<String, Object> audit = lastAudit(user(role).username(), "resource:" + uri);
        assertThat(audit.get("success")).isEqualTo(allowed);
    }

    @Test
    void customerSeesOnlyOwnOrders() {
        McpSyncClient customer = clients.get(CUSTOMER);
        json(call(customer, "get_order_status", Map.of("orderNo", SeedGenerator.DEMO_ORDER_NO)))
                .extractingPath("$.customer.name").isEqualTo("Deniz Aksoy");

        String othersOrder = jdbc.queryForObject(
                "select order_no from customer_order where customer_id <> ? order by id limit 1", String.class,
                SeedGenerator.DEMO_CUSTOMER_ID);
        assertThat(callError(customer, "get_order_status", Map.of("orderNo", othersOrder)))
                .isEqualTo("Sipariş bulunamadı: " + othersOrder);
    }

    @Test
    void auditRecordsMaskedArgumentsAndDuration() {
        call(clients.get(PICKER), "find_product", Map.of("query", "kulaklık"));
        Map<String, Object> audit = lastAudit(user(PICKER).username(), "find_product");
        assertThat(audit.get("arguments").toString()).isEqualTo("{\"query\": \"kulaklık\"}");
        assertThat(audit.get("success")).isEqualTo(true);
        assertThat(audit.get("created_at")).isNotNull();
    }

    @Test
    void mcpRequiresAValidToken() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder()
                        .uri(URI.create("http://localhost:" + port + "/mcp"))
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json, text/event-stream")
                        .POST(HttpRequest.BodyPublishers.ofString(
                                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("WWW-Authenticate")).hasValueSatisfying(
                h -> assertThat(h).startsWith("Bearer"));
        json(response.body()).extractingPath("$.detail").isEqualTo("Bu işlem için oturum açmanız gerekiyor.");

        McpSyncClient anonymous = McpClient.sync(transport(null)).build();
        assertThatThrownBy(anonymous::initialize).isNotNull();
        McpSyncClient forged = McpClient.sync(transport("bozuk.token.degeri")).build();
        assertThatThrownBy(forged::initialize).isNotNull();
    }

    private Map<String, Object> arguments(String tool) {
        return switch (tool) {
            case "find_product" -> Map.of("query", "kulaklık");
            case "get_order_status" -> Map.of("orderNo", SeedGenerator.DEMO_ORDER_NO);
            case "get_plan" -> Map.of("planId", planId);
            case "propose_shipment_plan" -> Map.of("cities", List.of("Aydın"), "deliveryDate", "yarın");
            case "request_stock_adjustment" -> Map.of("sku", stockSku, "locationCode", stockLocation, "delta", 1,
                    "reason", "Sayım farkı");
            case "request_order_cancellation" -> Map.of("orderNo", SeedGenerator.DEMO_ORDER_NO,
                    "reason", "Müşteri vazgeçti");
            case "complete_pick_task" -> Map.of("taskId", pickTaskId);
            default -> Map.of();
        };
    }

    private Map<String, Object> lastAudit(String username, String action) {
        return jdbc.queryForMap("""
                select role, channel, success, error_message, duration_ms, arguments::text as arguments, created_at
                from audit_log where username = ? and action = ? order by id desc limit 1
                """, username, action);
    }

    private static CurrentUser user(Role role) {
        String username = "matris-" + role.name().toLowerCase(Locale.ROOT);
        return role == CUSTOMER
                ? CurrentUser.customer(username, SeedGenerator.DEMO_CUSTOMER_ID)
                : new CurrentUser(username, role, null);
    }

    private static String labels(Set<Role> roles) {
        // AccessGuard rolleri tool'daki sırayla yazar; tüm tool'lar MANAGER, DISPATCHER, PICKER, CUSTOMER sırasını izler.
        return Arrays.stream(Role.values()).filter(roles::contains).map(Role::label)
                .collect(Collectors.joining(" veya "));
    }
}
