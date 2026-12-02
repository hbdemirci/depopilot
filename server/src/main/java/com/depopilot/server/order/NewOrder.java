package com.depopilot.server.order;

import java.time.LocalDate;
import java.util.List;

/** Yeni sipariş komutu (simülatör ve ileride REST tarafından kullanılır). */
public record NewOrder(long customerId, OrderPriority priority, LocalDate dueDate, String note,
        List<NewOrderLine> lines) {

    public record NewOrderLine(long productId, int quantity) {
    }
}
