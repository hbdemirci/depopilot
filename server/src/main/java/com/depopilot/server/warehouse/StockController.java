package com.depopilot.server.warehouse;

import com.depopilot.server.catalog.ProductCategory;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.warehouse.WarehouseViews.LowStockItem;
import com.depopilot.server.warehouse.WarehouseViews.ProductStockView;
import com.depopilot.server.warehouse.WarehouseViews.StockEntryView;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stock")
class StockController {

    private final WarehouseService warehouse;

    StockController(WarehouseService warehouse) {
        this.warehouse = warehouse;
    }

    /** Stok kayıtları (ürün × lokasyon). */
    @GetMapping
    PageResponse<StockEntryView> entries(@RequestParam(required = false) String q,
            @RequestParam(required = false) String locationCode,
            @RequestParam(required = false) String aisle,
            @RequestParam(required = false) ProductCategory category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) int size) {
        return warehouse.stockEntries(q, locationCode, aisle, category, page, size);
    }

    /** Ürün bazında toplam stok ve raf dağılımı. */
    @GetMapping("/products")
    PageResponse<ProductStockView> products(@RequestParam(required = false) String q,
            @RequestParam(required = false) ProductCategory category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) int size) {
        return warehouse.productStock(q, category, page, size);
    }

    @GetMapping("/products/{sku}")
    ProductStockView product(@PathVariable String sku) {
        return warehouse.productStockBySku(sku);
    }

    /** Yeniden sipariş seviyesinin altındaki ürünler. */
    @GetMapping("/low")
    List<LowStockItem> lowStock() {
        return warehouse.lowStock();
    }
}
