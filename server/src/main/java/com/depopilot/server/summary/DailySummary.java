package com.depopilot.server.summary;

import com.depopilot.server.fleet.VehicleView;
import com.depopilot.server.order.OrderViews.OrderSummary;
import com.depopilot.server.order.StatusCount;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Günün operasyon özeti. {@code overdueOrders} en eski teslim tarihli ilk kayıtlardır; toplamı
 * {@code overdueCount}. Bekleyen onaylar onay akışı eklenince (Faz 5) bu özete girecek.
 */
public record DailySummary(LocalDate date, LocalDateTime generatedAt, long openOrders,
        List<StatusCount> openOrdersByStatus, long dueToday, long dueTomorrow, long overdueCount,
        List<OrderSummary> overdueOrders, int lowStockCount, List<VehicleView> availableVehicles,
        int unavailableVehicleCount) {
}
