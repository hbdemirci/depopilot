package com.depopilot.server.mcp;

import static com.depopilot.server.security.Role.DISPATCHER;
import static com.depopilot.server.security.Role.MANAGER;
import static com.depopilot.server.security.Role.PICKER;

import com.depopilot.server.audit.AuditArguments;
import com.depopilot.server.mcp.McpViews.FindProductResult;
import com.depopilot.server.mcp.McpViews.LowStockEntry;
import com.depopilot.server.mcp.McpViews.LowStockResult;
import com.depopilot.server.mcp.McpViews.ProductMatch;
import com.depopilot.server.security.AccessGuard;
import com.depopilot.server.warehouse.WarehouseService;
import com.depopilot.server.warehouse.WarehouseViews.LowStockItem;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.util.List;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
class InventoryTools {

    private final McpToolRunner runner;
    private final AccessGuard accessGuard;
    private final WarehouseService warehouse;

    InventoryTools(McpToolRunner runner, AccessGuard accessGuard, WarehouseService warehouse) {
        this.runner = runner;
        this.accessGuard = accessGuard;
        this.warehouse = warehouse;
    }

    @McpTool(name = "find_product", title = "Ürün ve raf stoğu ara",
            description = """
                    Ürünleri SKU veya ad ile arar; her ürünün toplam stoğunu ve hangi raf lokasyonunda kaç adet \
                    olduğunu döner. "Kablosuz kulaklık nerede?", "ELK-1006'dan kaç tane var?", "matkap hangi \
                    rafta?" gibi sorularda kullan. Arama Türkçe karakter ve büyük/küçük harf duyarsızdır; en fazla \
                    20 ürün döner, fazlası varsa hasMore=true olur.""",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
                    openWorldHint = false))
    public CallToolResult findProduct(
            @McpToolParam(description = "SKU (ör. ELK-1006) ya da ürün adının bir kısmı (ör. kulaklık)")
            String query) {
        return runner.run("find_product", AuditArguments.of("query", query), () -> {
            accessGuard.require(MANAGER, DISPATCHER, PICKER);
            String text = ToolArguments.requireText(query, "query");
            var page = warehouse.productStock(text, null, 0, McpToolRunner.MAX_ITEMS);
            List<ProductMatch> items = page.items().stream().map(ProductMatch::from).toList();
            String message = items.isEmpty() ? "'" + text + "' ile eşleşen ürün bulunamadı." : null;
            return new FindProductResult(text, page.totalItems(), items, page.hasMore(), message,
                    page.items().stream().map(p -> Ref.product(p.id(), p.sku())).toList());
        });
    }

    @McpTool(name = "list_low_stock", title = "Kritik stok listesi",
            description = """
                    Toplam stoğu yeniden sipariş seviyesinin altına düşmüş (kritik stoktaki) ürünleri, eksik \
                    miktarı en büyük olandan başlayarak döner. "Hangi ürünler azaldı?", "kritik stok var mı?", \
                    "neyi sipariş etmeliyiz?" sorularında kullan. En fazla 20 ürün döner; toplam sayı totalItems \
                    alanındadır.""",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
                    openWorldHint = false))
    public CallToolResult listLowStock() {
        return runner.run("list_low_stock", AuditArguments.of(), () -> {
            accessGuard.require(MANAGER, DISPATCHER);
            List<LowStockItem> all = warehouse.lowStock();
            List<LowStockEntry> items = all.stream().limit(McpToolRunner.MAX_ITEMS).map(LowStockEntry::from)
                    .toList();
            return new LowStockResult(all.size(), items, all.size() > items.size());
        });
    }
}
