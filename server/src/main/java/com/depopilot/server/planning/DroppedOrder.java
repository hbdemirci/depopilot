package com.depopilot.server.planning;

/** Plana alınamayan sipariş (plan kaydında JSON olarak saklanır). */
public record DroppedOrder(long orderId, String orderNo, DropReason reason) {
}
