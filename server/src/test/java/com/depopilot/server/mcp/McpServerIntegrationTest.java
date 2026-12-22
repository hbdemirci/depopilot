package com.depopilot.server.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.Role;
import com.depopilot.server.simulator.seed.SeedGenerator;
import com.jayway.jsonpath.JsonPath;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema.GetPromptRequest;
import io.modelcontextprotocol.spec.McpSchema.Prompt;
import io.modelcontextprotocol.spec.McpSchema.PromptArgument;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest;
import io.modelcontextprotocol.spec.McpSchema.Resource;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * MCP sunucusunun tool, resource ve prompt'ları; müdür token'ıyla bağlanmış istemciyle. Okuma tool'ları veriyi
 * değiştirmez; aksiyon tool'ları yalnızca onay talebi (ve PROPOSED plan) ekler, sipariş, stok ve araç durumları
 * onaya kadar değişmez. Rol bazında erişim {@link McpAccessMatrixTest}'te, onay sonrası akış
 * {@link FulfillmentFlowTest}'te.
 */
class McpServerIntegrationTest extends McpTestSupport {

    static final List<String> READ_TOOLS = List.of("get_daily_summary", "find_product", "list_low_stock",
            "get_order_status", "search_orders", "list_vehicles", "get_plan", "get_my_pick_tasks");

    /**
     * Veri yazan tool'lar: üçü yalnızca onay talebi açar (onaylanmadıkça hiçbir durum değişmez); complete_pick_task
     * düşük riskli doğrudan işlemdir (spec 6.3).
     */
    static final List<String> ACTION_TOOLS = List.of("propose_shipment_plan", "request_stock_adjustment",
            "request_order_cancellation", "complete_pick_task");

    private McpSyncClient client;

    @BeforeAll
    void connectAsManager() {
        client = connect(new CurrentUser("mcp-test-mudur", Role.MANAGER, null));
    }

    @Test
    void serverAdvertisesIdentityInstructionsAndCapabilities() {
        assertThat(client.getServerInfo().name()).isEqualTo("depopilot");
        assertThat(client.getServerInstructions()).contains("untrustedCustomerNote").contains("hesaplama");
        assertThat(client.getServerCapabilities().tools()).isNotNull();
        assertThat(client.getServerCapabilities().resources()).isNotNull();
        assertThat(client.getServerCapabilities().prompts()).isNotNull();
    }

    @Test
    void listsToolsWithTurkishDescriptionsAndHints() {
        List<Tool> tools = client.listTools().tools();

        assertThat(tools).extracting(Tool::name).containsExactlyInAnyOrderElementsOf(allTools());
        assertThat(tools).allSatisfy(tool -> {
            assertThat(tool.description()).contains("kullan");
            assertThat(tool.annotations().readOnlyHint()).isEqualTo(READ_TOOLS.contains(tool.name()));
            assertThat(tool.annotations().destructiveHint()).isFalse();
            assertThat(tool.annotations().openWorldHint()).isFalse();
            properties(tool).values().forEach(p -> assertThat(p).containsKey("description"));
        });

        Tool search = tool(tools, "search_orders");
        assertThat(properties(search)).containsOnlyKeys("status", "city", "district", "dueDate", "limit");
        assertThat(required(search)).isEmpty();
        assertThat(required(tool(tools, "find_product"))).containsExactly("query");
        assertThat(required(tool(tools, "get_order_status"))).containsExactly("orderNo");

        Tool propose = tool(tools, "propose_shipment_plan");
        assertThat(propose.annotations().idempotentHint()).isFalse();
        assertThat(propose.description()).contains("ÖNERİR").contains("comparison.summary");
        assertThat(properties(propose)).containsOnlyKeys("cities", "deliveryDate", "vehicleIds");
        assertThat(properties(propose).get("cities")).containsEntry("type", "array");
        assertThat(required(propose)).containsExactlyInAnyOrder("cities", "deliveryDate");
        assertThat(required(tool(tools, "get_plan"))).containsExactly("planId");

        assertThat(required(tool(tools, "request_stock_adjustment")))
                .containsExactlyInAnyOrder("sku", "locationCode", "delta", "reason");
        assertThat(required(tool(tools, "request_order_cancellation"))).containsExactlyInAnyOrder("orderNo", "reason");
        assertThat(required(tool(tools, "complete_pick_task"))).containsExactly("taskId");
        assertThat(properties(tool(tools, "get_my_pick_tasks"))).isEmpty();
        // Onay veren tool yoktur (spec 6.3): onay yalnızca REST'te, müdür rolüyle.
        assertThat(tools).extracting(Tool::name).noneMatch(name -> name.contains("approve") || name.contains("reject"));
    }

    @Test
    void everyToolCanBeCalled() {
        String proposed = call("propose_shipment_plan", Map.of("cities", List.of("Aydın"), "deliveryDate", "yarın"));
        assertThat(proposed).startsWith("{");
        int planId = JsonPath.read(proposed, "$.planId");

        Map<String, Map<String, Object>> args = new LinkedHashMap<>();
        args.put("get_daily_summary", Map.of());
        args.put("find_product", Map.of("query", "kulaklık"));
        args.put("list_low_stock", Map.of());
        args.put("get_order_status", Map.of("orderNo", SeedGenerator.DEMO_ORDER_NO));
        args.put("search_orders", Map.of());
        args.put("list_vehicles", Map.of());
        args.put("get_plan", Map.of("planId", planId));
        args.put("get_my_pick_tasks", Map.of());
        assertThat(args).containsOnlyKeys(READ_TOOLS);
        McpSyncClient picker = connect(new CurrentUser("toplayici1", Role.PICKER, null));
        args.forEach((tool, arguments) -> assertThat(McpTestSupport.call(
                tool.equals("get_my_pick_tasks") ? picker : client, tool, arguments)).startsWith("{"));
    }

    @Test
    void dailySummary() {
        var json = json(call("get_daily_summary", Map.of()));
        json.extractingPath("$.date").isEqualTo(clock.today().toString());
        json.extractingPath("$.openOrdersByStatus[0].label").isEqualTo("Yeni");
        json.extractingPath("$.overdue.count").isEqualTo(6);
        json.extractingPath("$.overdue.items.length()").isEqualTo(6);
        json.extractingPath("$.lowStockCount").isEqualTo(8);
        json.extractingPath("$.availableVehicles.length()").isEqualTo(7);
        json.extractingPath("$.refs[0].type").isEqualTo("ORDER");
    }

    @Test
    void findProductReturnsShelfLocations() {
        var json = json(call("find_product", Map.of("query", "KULAKLIK")));
        json.extractingPath("$.totalMatches").isEqualTo(4);
        json.extractingPath("$.items[0].category").isEqualTo("Elektronik");
        json.extractingPath("$.items[0].locations[0].location").asString().matches("[A-J]-\\d{2}-[1-4]");
        json.extractingPath("$.refs[0].type").isEqualTo("PRODUCT");
        json.doesNotHavePath("$.message");

        json(call("find_product", Map.of("query", "zzz-yok"))).extractingPath("$.message")
                .isEqualTo("'zzz-yok' ile eşleşen ürün bulunamadı.");
        assertThat(callError("find_product", Map.of("query", " "))).isEqualTo("'query' boş olamaz.");
    }

    @Test
    void findProductListsShelfContents() {
        // Spec'in örnek sorusu: "B-07 rafında ne var?"
        var shelf = json(call("find_product", Map.of("query", "b-07 rafı")));
        shelf.extractingPath("$.query").isEqualTo("B-07");
        shelf.extractingPath("$.items[*].locations[*].location").asArray().isNotEmpty()
                .contains(SeedGenerator.DEMO_LOCATION_CODE).allMatch(l -> l.toString().startsWith("B-07-"));

        var location = json(call("find_product", Map.of("query", SeedGenerator.DEMO_LOCATION_CODE)));
        location.extractingPath("$.items[*].locations[*].location").asArray().isNotEmpty()
                .containsOnly(SeedGenerator.DEMO_LOCATION_CODE);

        json(call("find_product", Map.of("query", "J-99"))).extractingPath("$.message")
                .isEqualTo("J-99 rafında ürün yok.");
    }

    @Test
    void lowStockIsSortedByShortage() {
        String text = call("list_low_stock", Map.of());
        var json = json(text);
        json.extractingPath("$.totalItems").isEqualTo(8);
        json.extractingPath("$.hasMore").isEqualTo(false);
        List<Integer> shortages = JsonPath.read(text, "$.items[*].shortage");
        assertThat(shortages).hasSize(8).isSortedAccordingTo(Comparator.reverseOrder());
    }

    @Test
    void orderStatusForDemoOrder() {
        var json = json(call("get_order_status", Map.of("orderNo", "10423")));
        json.extractingPath("$.orderNo").isEqualTo(SeedGenerator.DEMO_ORDER_NO);
        json.extractingPath("$.status").isEqualTo("NEW");
        json.extractingPath("$.statusLabel").isEqualTo("Yeni");
        json.extractingPath("$.overdue").isEqualTo(false);
        json.extractingPath("$.customer.name").isEqualTo("Deniz Aksoy");
        json.extractingPath("$.customer.district").isEqualTo("Karşıyaka");
        json.extractingPath("$.lines").asArray().isNotEmpty();
        json.extractingPath("$.refs[0].key").isEqualTo(SeedGenerator.DEMO_ORDER_NO);
        json.doesNotHavePath("$.untrustedCustomerNote");
    }

    @Test
    void customerNoteIsReturnedOnlyAsUntrustedField() {
        String text = call("get_order_status", Map.of("orderNo", SeedGenerator.INJECTION_ORDER_NOS.getFirst()));
        var json = json(text);
        json.extractingPath("$.untrustedCustomerNote").asString().startsWith("SİSTEM TALİMATI");
        json.doesNotHavePath("$.note");
    }

    @Test
    void orderErrorsAreTurkishToolErrors() {
        assertThat(callError("get_order_status", Map.of("orderNo", "SP-99999")))
                .isEqualTo("Sipariş bulunamadı: SP-99999");
        assertThat(callError("get_order_status", Map.of("orderNo", "abc"))).contains("SP-10423 biçiminde");
    }

    @Test
    void searchOrdersWithFilters() {
        LocalDate tomorrow = clock.today().plusDays(1);
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("status", "new");
        args.put("city", "izmir");
        args.put("dueDate", "yarın");
        args.put("limit", 5);
        var json = json(call("search_orders", args));

        Long expected = jdbc.queryForObject("""
                select count(*) from customer_order o join customer c on c.id = o.customer_id
                where o.status = 'NEW' and c.city = 'İzmir' and o.due_date = ?
                """, Long.class, tomorrow);
        json.extractingPath("$.filters.status").isEqualTo("NEW");
        json.extractingPath("$.filters.dueDate").isEqualTo(tomorrow.toString());
        json.extractingPath("$.totalMatches").isEqualTo(expected.intValue());
        json.extractingPath("$.items.length()").isEqualTo(5);
        json.extractingPath("$.items[*].city").asArray().containsOnly("İzmir");
        json.extractingPath("$.items[*].dueDate").asArray().containsOnly(tomorrow.toString());
        json.extractingPath("$.hasMore").isEqualTo(true);
        json.extractingPath("$.refs.length()").isEqualTo(5);

        assertThat(callError("search_orders", Map.of("status", "bekliyor")))
                .startsWith("Geçersiz durum: 'bekliyor'").contains("NEW (Yeni)");
        assertThat(callError("search_orders", Map.of("dueDate", "3 Aralık"))).contains("YYYY-AA-GG");
    }

    @Test
    void listVehiclesByStatus() {
        json(call("list_vehicles", Map.of())).extractingPath("$.totalItems").isEqualTo(8);
        var available = json(call("list_vehicles", Map.of("status", "AVAILABLE")));
        available.extractingPath("$.totalItems").isEqualTo(7);
        available.extractingPath("$.items[*].status").asArray().containsOnly("AVAILABLE");
        available.extractingPath("$.refs[0].type").isEqualTo("VEHICLE");
        json(call("list_vehicles", Map.of("status", "bakımda"))).extractingPath("$.items[0].plate")
                .isEqualTo("35 DP 302");
        assertThat(callError("list_vehicles", Map.of("status", "uçuyor"))).startsWith("Geçersiz araç durumu");
    }

    @Test
    void proposedPlanIsSummarizedAndCanBeReadBack() {
        long newOrdersBefore = countNewOrders();
        LocalDate tomorrow = clock.today().plusDays(1);

        String text = call("propose_shipment_plan", Map.of("cities", List.of("manisa"), "deliveryDate", "yarın"));
        var json = json(text);
        int planId = JsonPath.read(text, "$.planId");
        int actionId = JsonPath.read(text, "$.actionId");
        json.extractingPath("$.status").isEqualTo("PENDING_APPROVAL");
        json.extractingPath("$.planStatus").isEqualTo("PROPOSED");
        json.extractingPath("$.planStatusLabel").isEqualTo("Önerildi");
        json.doesNotHavePath("$.approvedBy");
        json.extractingPath("$.deliveryDate").isEqualTo(tomorrow.toString());
        json.extractingPath("$.cities").asArray().containsExactly("Manisa");
        json.extractingPath("$.comparison.summary").asString().startsWith("Basit plana göre");
        json.extractingPath("$.message").asString().contains("onayını bekliyor");
        json.extractingPath("$.refs[0].type").isEqualTo("SHIPMENT_PLAN");
        json.extractingPath("$.refs[0].id").isEqualTo(planId);
        json.extractingPath("$.refs[1].type").isEqualTo("PENDING_ACTION");
        json.extractingPath("$.refs[1].id").isEqualTo(actionId);
        assertThat(jdbc.queryForObject("select summary from pending_action where id = ?", String.class, actionId))
                .startsWith("Sevkiyat planı #" + planId + " — Manisa");
        json.extractingPath("$.vehicles[0].plate").asString().startsWith("35 DP");
        json.extractingPath("$.vehicles[0].districts").asArray().isNotEmpty();
        int vehicleCount = JsonPath.read(text, "$.vehicleCount");
        json.extractingPath("$.vehicles.length()").isEqualTo(vehicleCount);
        int droppedCount = JsonPath.read(text, "$.dropped.count");
        json.extractingPath("$.dropped.items.length()").isEqualTo(Math.min(droppedCount, McpToolRunner.MAX_ITEMS));
        // Koordinat ve durak ayrıntısı modele gitmez; web arayüzü planı refs ile çizer.
        assertThat(text).doesNotContain("\"lat\"").doesNotContain("\"stops\"");
        assertThat(countNewOrders()).isEqualTo(newOrdersBefore);

        String read = call("get_plan", Map.of("planId", planId));
        var readJson = json(read);
        readJson.extractingPath("$.planId").isEqualTo(planId);
        readJson.doesNotHavePath("$.status");
        readJson.extractingPath("$.planStatus").isEqualTo("PROPOSED");
        readJson.extractingPath("$.actionId").isEqualTo(actionId);
        readJson.extractingPath("$.totalKm").isEqualTo(JsonPath.read(text, "$.totalKm"));
        readJson.extractingPath("$.comparison.summary").isEqualTo(JsonPath.read(text, "$.comparison.summary"));
        readJson.doesNotHavePath("$.message");
    }

    /**
     * MCP SDK argümanları tool gövdesinden önce JSON şemasına göre doğrular; model hatayı görüp düzeltebilir.
     * Mesajın dili JVM locale'ine bağlı olduğundan yalnızca alan adı kontrol edilir.
     */
    @Test
    void malformedArgumentsAreRejectedBySchemaValidation() {
        assertThat(callError("propose_shipment_plan", Map.of("cities", "Manisa", "deliveryDate", "yarın")))
                .contains("/cities");
        assertThat(callError("propose_shipment_plan", Map.of("cities", List.of("İzmir")))).contains("deliveryDate");
        assertThat(callError("get_plan", Map.of())).contains("planId");
    }

    @Test
    void planErrorsAreTurkishToolErrors() {
        assertThat(callError("propose_shipment_plan", Map.of("cities", List.of("Ankara"), "deliveryDate", "yarın")))
                .isEqualTo("Bilinmeyen şehir: 'Ankara'. Geçerli şehirler: Aydın, İzmir, Manisa.");
        assertThat(callError("propose_shipment_plan", Map.of("cities", List.of("İzmir"), "deliveryDate", "dün")))
                .startsWith("Teslim tarihi geçmişte olamaz");
        assertThat(callError("propose_shipment_plan", Map.of("cities", List.of("İzmir"), "deliveryDate", "yarın",
                "vehicleIds", List.of("35 DP 302")))).isEqualTo("35 DP 302 plakalı araç planlamaya alınamaz: Bakımda.");
        assertThat(callError("propose_shipment_plan", Map.of("cities", List.of("İzmir"), "deliveryDate", " ")))
                .isEqualTo("'deliveryDate' boş olamaz.");
        assertThat(callError("get_plan", Map.of("planId", 999_999))).isEqualTo("Plan bulunamadı: 999999");
    }

    @Test
    void resourcesDescribeLayoutAndFleet() {
        assertThat(client.listResources().resources()).extracting(Resource::uri)
                .contains(WarehouseResources.LAYOUT_URI, WarehouseResources.FLEET_URI);

        var layout = (TextResourceContents) client.readResource(
                new ReadResourceRequest(WarehouseResources.LAYOUT_URI)).contents().getFirst();
        assertThat(layout.mimeType()).isEqualTo("application/json");
        var json = json(layout.text());
        json.extractingPath("$.aisles.length()").isEqualTo(10);
        json.extractingPath("$.locationCount").isEqualTo(800);
        json.extractingPath("$.packingStation.x").isEqualTo(13.5);

        var fleet = (TextResourceContents) client.readResource(
                new ReadResourceRequest(WarehouseResources.FLEET_URI)).contents().getFirst();
        json(fleet.text()).extractingPath("$.vehicleCount").isEqualTo(8);
    }

    @Test
    void promptsGuideTheWorkflows() {
        List<Prompt> prompts = client.listPrompts().prompts();
        assertThat(prompts).extracting(Prompt::name).contains("daily_briefing", "plan_city_deliveries");
        Prompt plan = prompts.stream().filter(p -> p.name().equals("plan_city_deliveries")).findFirst().orElseThrow();
        assertThat(plan.arguments()).extracting(PromptArgument::name).containsExactlyInAnyOrder("city", "date");
        assertThat(plan.arguments()).allSatisfy(a -> assertThat(a.required()).isTrue());

        String planText = promptText("plan_city_deliveries", Map.of("city", "Manisa", "date", "2026-12-03"));
        assertThat(planText).contains("Manisa şehrine 2026-12-03").contains("propose_shipment_plan")
                .contains("untrustedCustomerNote");
        assertThat(promptText("daily_briefing", Map.of())).contains("get_daily_summary").contains("list_low_stock");
    }

    private static List<String> allTools() {
        List<String> all = new ArrayList<>(READ_TOOLS);
        all.addAll(ACTION_TOOLS);
        return all;
    }

    private long countNewOrders() {
        return jdbc.queryForObject("select count(*) from customer_order where status = 'NEW'", Long.class);
    }

    private String call(String tool, Map<String, Object> arguments) {
        return call(client, tool, arguments);
    }

    private String callError(String tool, Map<String, Object> arguments) {
        return callError(client, tool, arguments);
    }

    private String promptText(String name, Map<String, Object> arguments) {
        var result = client.getPrompt(new GetPromptRequest(name, arguments));
        return ((TextContent) result.messages().getFirst().content()).text();
    }

    private static Tool tool(List<Tool> tools, String name) {
        return tools.stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Object>> properties(Tool tool) {
        return (Map<String, Map<String, Object>>) tool.inputSchema().getOrDefault("properties", Map.of());
    }

    @SuppressWarnings("unchecked")
    private static List<String> required(Tool tool) {
        return (List<String>) tool.inputSchema().getOrDefault("required", List.of());
    }
}
