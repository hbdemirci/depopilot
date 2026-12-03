package com.depopilot.server.warehouse;

/** STOCK_ADJUSTMENT talebinin parametreleri; {@code reason} talep edenin serbest metnidir. */
public record StockAdjustmentPayload(long productId, String sku, long locationId, String locationCode, int delta,
        String reason) {
}
