package com.depopilot.server.summary;

import com.depopilot.server.approval.ApprovalService;
import com.depopilot.server.approval.ApprovalViews.PendingOverview;
import com.depopilot.server.fleet.FleetService;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.fleet.VehicleView;
import com.depopilot.server.order.OrderService;
import com.depopilot.server.order.StatusCount;
import com.depopilot.server.warehouse.WarehouseService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DailySummaryService {

    /** Özette ayrıntısıyla gösterilen geciken sipariş sayısı. */
    static final int OVERDUE_PREVIEW = 10;

    /** Özette ayrıntısıyla gösterilen bekleyen onay sayısı. */
    static final int PENDING_PREVIEW = 5;

    private final OrderService orders;
    private final WarehouseService warehouse;
    private final FleetService fleet;
    private final ApprovalService approvals;
    private final Clock clock;

    public DailySummaryService(OrderService orders, WarehouseService warehouse, FleetService fleet,
            ApprovalService approvals, Clock clock) {
        this.orders = orders;
        this.warehouse = warehouse;
        this.fleet = fleet;
        this.approvals = approvals;
        this.clock = clock;
    }

    public DailySummary today() {
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MINUTES);
        LocalDate today = now.toLocalDate();
        List<StatusCount> byStatus = orders.openStatusCounts();
        OrderService.Overdue overdue = orders.overdue(today, OVERDUE_PREVIEW);
        List<VehicleView> vehicles = fleet.list(null);
        List<VehicleView> available = vehicles.stream().filter(v -> v.status() == VehicleStatus.AVAILABLE).toList();
        PendingOverview pending = approvals.pendingOverview(PENDING_PREVIEW);
        return new DailySummary(today, now, byStatus.stream().mapToLong(StatusCount::count).sum(), byStatus,
                orders.countOpenDueOn(today), orders.countOpenDueOn(today.plusDays(1)), overdue.total(),
                overdue.items(), warehouse.lowStock().size(), available, vehicles.size() - available.size(),
                pending.count(), pending.latest());
    }
}
