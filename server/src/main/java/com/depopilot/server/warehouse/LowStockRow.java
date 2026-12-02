package com.depopilot.server.warehouse;

import com.depopilot.server.catalog.ProductCategory;

/** {@link StockRepository#findLowStock()} sorgusunun ham satırı. */
public record LowStockRow(String sku, String name, ProductCategory category, Long totalQuantity,
        Integer reorderLevel) {
}
