package com.depopilot.server.order;

/** CANCEL_ORDER talebinin parametreleri; {@code reason} talep edenin serbest metnidir. */
public record CancelOrderPayload(long orderId, String orderNo, String reason) {
}
