package com.depopilot.server.mcp;

import static com.depopilot.server.security.Role.DISPATCHER;
import static com.depopilot.server.security.Role.MANAGER;
import static com.depopilot.server.security.Role.PICKER;

import com.depopilot.server.approval.PendingAction;
import com.depopilot.server.approval.Requester;
import com.depopilot.server.audit.AuditArguments;
import com.depopilot.server.mcp.McpViews.ActionRequestResult;
import com.depopilot.server.mcp.McpViews.FindProductResult;
import com.depopilot.server.mcp.McpViews.LowStockEntry;
import com.depopilot.server.mcp.McpViews.LowStockResult;
import com.depopilot.server.mcp.McpViews.ProductMatch;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.security.AccessGuard;
import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.warehouse.ShelfCode;
import com.depopilot.server.warehouse.StockAdjustmentPayload;
import com.depopilot.server.warehouse.StockAdjustmentService;
import com.depopilot.server.warehouse.StockAdjustmentService.AdjustmentRequest;
import com.depopilot.server.warehouse.WarehouseService;
import com.depopilot.server.warehouse.WarehouseViews.LowStockItem;
import com.depopilot.server.warehouse.WarehouseViews.ProductStockView;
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
    private final StockAdjustmentService adjustments;

    InventoryTools(McpToolRunner runner, AccessGuard accessGuard, WarehouseService warehouse,
            StockAdjustmentService adjustments) {
        this.runner = runner;
        this.accessGuard = accessGuard;
        this.warehouse = warehouse;
        this.adjustments = adjustments;
    }

    @McpTool(name = "find_product", title = "Ürün ve raf stoğu ara",
            description = """
                    Ürünleri SKU, ad ya da raf kodu ile arar; her ürünün toplam stoğunu ve hangi raf lokasyonunda \
                    kaç adet olduğunu döner. "Kablosuz kulaklık nerede?", "ELK-1006'dan kaç tane var?", "matkap \
                    hangi rafta?", "B-07 rafında ne var?" gibi sorularda kullan. Arama Türkçe karakter ve büyük/küçük harf duyarsızdır; en fazla \
                    20 ürün döner, fazlası varsa hasMore=true olur.""",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
                    openWorldHint = false))
    public CallToolResult findProduct(
            @McpToolParam(description = "SKU (ör. ELK-1006), ürün adının bir kısmı (ör. kulaklık) ya da raf kodu "
                    + "(ör. B-07 veya B-07-2)")
            String query) {
        return runner.run("find_product", AuditArguments.of("query", query), () -> {
            accessGuard.require(MANAGER, DISPATCHER, PICKER);
            String text = ToolArguments.requireText(query, "query");
            var shelf = ShelfCode.parse(text);
            if (shelf.isPresent()) {
                return shelfResult(shelf.get());
            }
            var page = warehouse.productStock(text, null, 0, McpToolRunner.MAX_ITEMS);
            List<ProductMatch> items = page.items().stream().map(ProductMatch::from).toList();
            String message = items.isEmpty() ? "'" + text + "' ile eşleşen ürün bulunamadı." : null;
            return new FindProductResult(text, page.totalItems(), items, page.hasMore(), message,
                    page.items().stream().map(p -> Ref.product(p.id(), p.sku())).toList());
        });
    }

    private FindProductResult shelfResult(ShelfCode shelf) {
        List<ProductStockView> all = warehouse.shelfContents(shelf);
        List<ProductStockView> shown = all.stream().limit(McpToolRunner.MAX_ITEMS).toList();
        String message = all.isEmpty() ? shelf.code() + " rafında ürün yok."
                : shelf.code() + " rafındaki ürünler. locations yalnızca bu raftaki miktarı, totalQuantity depodaki "
                        + "toplam stoğu gösterir.";
        return new FindProductResult(shelf.code(), all.size(), shown.stream().map(ProductMatch::from).toList(),
                all.size() > shown.size(), message, shown.stream().map(p -> Ref.product(p.id(), p.sku())).toList());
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

    @McpTool(name = "request_stock_adjustment", title = "Stok düzeltme talebi",
            description = """
                    Bir raf lokasyonundaki stok için DÜZELTME TALEBİ açar (ör. sayımda eksik/fazla çıktı, hasarlı \
                    ürün). Stok hemen değişmez; talep müdür onayına düşer (status = PENDING_APPROVAL). "C-07-3'te \
                    ELK-1006 sayımda 4 eksik çıktı, düzelt", "B-07-2'ye 10 adet ekle" gibi isteklerde kullan. \
                    delta pozitifse eklenir, negatifse düşülür; lokasyondaki miktarı eksiye düşüremez. Lokasyon \
                    ve miktarı bilmiyorsan önce find_product kullan. Gerekçeyi kullanıcıdan al; kendin uydurma. \
                    Kullanıcıya "düzeltildi" deme, "talebiniz onay bekliyor" de.""",
            annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = false,
                    openWorldHint = false))
    public CallToolResult requestStockAdjustment(
            @McpToolParam(description = "Ürün SKU'su, ör. ELK-1006") String sku,
            @McpToolParam(description = "Raf lokasyonu kodu, ör. C-07-3") String locationCode,
            @McpToolParam(description = "Miktar değişimi: eklemek için pozitif (ör. 10), düşmek için negatif (ör. -4)")
            Integer delta,
            @McpToolParam(description = "Düzeltme gerekçesi (kullanıcının ifadesiyle, en fazla 300 karakter)")
            String reason) {
        return runner.run("request_stock_adjustment", AuditArguments.of("sku", sku, "locationCode", locationCode,
                "delta", delta, "reason", reason), () -> {
            CurrentUser user = accessGuard.require(MANAGER, DISPATCHER);
            if (delta == null) {
                throw new InvalidInputException("'delta' boş olamaz.");
            }
            AdjustmentRequest request = adjustments.request(ToolArguments.requireText(sku, "sku"),
                    ToolArguments.requireText(locationCode, "locationCode"), delta, reason, Requester.mcp(user));
            PendingAction action = request.action();
            StockAdjustmentPayload payload = request.payload();
            String message = "Stok düzeltme talebi oluşturuldu (talep #%d) ve müdür onayını bekliyor. Stok henüz "
                    .formatted(action.getId()) + "değişmedi.";
            return ActionRequestResult.from(action, false, message,
                    List.of(Ref.product(payload.productId(), payload.sku())));
        });
    }
}
