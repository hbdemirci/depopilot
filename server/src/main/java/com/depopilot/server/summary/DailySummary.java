package com.depopilot.server.summary;

import com.depopilot.server.approval.ApprovalViews.ApprovalView;
import com.depopilot.server.fleet.VehicleView;
import com.depopilot.server.order.OrderViews.OrderSummary;
import com.depopilot.server.order.StatusCount;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Günün operasyon özeti. {@code overdueOrders} en eski teslim tarihli ilk kayıtlardır; toplamı
 * {@code overdueCount}. {@code pendingApprovals} en yeni bekleyen onay talepleridir; toplamı
 * {@code pendingApprovalCount}.
 */
public record DailySummary(LocalDate date, LocalDateTime generatedAt, long openOrders,
        List<StatusCount> openOrdersByStatus, long dueToday, long dueTomorrow, long overdueCount,
        List<OrderSummary> overdueOrders, int lowStockCount, List<VehicleView> availableVehicles,
        int unavailableVehicleCount, long pendingApprovalCount, List<ApprovalView> pendingApprovals) {
}
