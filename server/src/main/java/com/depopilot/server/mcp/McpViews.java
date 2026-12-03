package com.depopilot.server.mcp;

import com.depopilot.server.approval.ActionStatus;
import com.depopilot.server.approval.ActionType;
import com.depopilot.server.approval.ApprovalViews.ApprovalView;
import com.depopilot.server.approval.PendingAction;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.fleet.VehicleView;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.order.OrderViews.OrderDetail;
import com.depopilot.server.order.OrderViews.OrderSummary;
import com.depopilot.server.order.StatusCount;
import com.depopilot.server.optimization.routing.PlanMetrics;
import com.depopilot.server.picking.PickingViews.CompletedTask;
import com.depopilot.server.picking.PickingViews.MyPickTasks;
import com.depopilot.server.picking.PickingViews.PickListSummary;
import com.depopilot.server.picking.PickingViews.PickTaskView;
import com.depopilot.server.planning.PlanProposal;
import com.depopilot.server.planning.PlanStatus;
import com.depopilot.server.planning.PlanViews.Comparison;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.planning.PlanViews.ShipmentView;
import com.depopilot.server.summary.DailySummary;
import com.depopilot.server.warehouse.WarehouseViews.LowStockItem;
import com.depopilot.server.warehouse.WarehouseViews.ProductStockView;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * MCP tool sonuçlarının kompakt biçimleri. Modelin ihtiyacı olmayan alanlar (koordinat, iç kimlikler)
 * çıkarılır; kimlikler yalnızca {@code refs} içinde taşınır. Müşteri serbest metni yalnızca
 * {@code untrustedCustomerNote} alanında döner.
 */
public final class McpViews {

    /** Aksiyon tool'larının sonucu: talep açıldı, etkiler müdür onayından sonra uygulanır (spec 10). */
    static final String PENDING_APPROVAL = "PENDING_APPROVAL";

    private McpViews() {
    }

    // ---- aksiyon tool'ları (request_stock_adjustment, request_order_cancellation)

    /**
     * Onaya düşen talep. {@code summary} sunucunun ürettiği özettir; kullanıcının yazdığı gerekçe buraya konmaz.
     *
     * @param alreadyRequested aynı kayıt için zaten bekleyen bir talep vardı; yenisi açılmadı
     */
    public record ActionRequestResult(String status, long actionId, ActionType type, String typeLabel,
            String summary, LocalDateTime expiresAt, boolean alreadyRequested, String message, List<Ref> refs) {

        static ActionRequestResult from(PendingAction a, boolean alreadyRequested, String message, List<Ref> refs) {
            List<Ref> all = new ArrayList<>();
            all.add(Ref.action(a.getId()));
            all.addAll(refs);
            return new ActionRequestResult(PENDING_APPROVAL, a.getId(), a.getType(), a.getType().label(),
                    a.getSummary(), a.getExpiresAt().truncatedTo(ChronoUnit.MINUTES), alreadyRequested, message,
                    List.copyOf(all));
        }
    }

    /** Bekleyen onay talebinin kısa hali (gerekçe ve payload modele verilmez). */
    public record ApprovalEntry(long actionId, String type, String summary, String requestedBy,
            LocalDateTime createdAt, LocalDateTime expiresAt) {

        static ApprovalEntry from(ApprovalView a) {
            return new ApprovalEntry(a.id(), a.typeLabel(), a.summary(), a.requestedBy(),
                    a.createdAt().truncatedTo(ChronoUnit.MINUTES), a.expiresAt().truncatedTo(ChronoUnit.MINUTES));
        }
    }

    public record PendingApprovals(long count, List<ApprovalEntry> items, boolean hasMore) {
    }

    // ---- get_daily_summary

    public record DailySummaryResult(LocalDate date, LocalDateTime now, long openOrders,
            List<StatusCountEntry> openOrdersByStatus, long dueToday, long dueTomorrow, Overdue overdue,
            int lowStockCount, List<VehicleEntry> availableVehicles, int unavailableVehicleCount,
            PendingApprovals pendingApprovals, List<Ref> refs) {

        static DailySummaryResult from(DailySummary s) {
            List<OrderListEntry> overdue = s.overdueOrders().stream().map(OrderListEntry::from).toList();
            List<ApprovalEntry> pending = s.pendingApprovals().stream().map(ApprovalEntry::from).toList();
            List<Ref> refs = new ArrayList<>();
            s.overdueOrders().forEach(o -> refs.add(Ref.order(o.id(), o.orderNo())));
            s.pendingApprovals().forEach(a -> refs.add(Ref.action(a.id())));
            return new DailySummaryResult(s.date(), s.generatedAt(), s.openOrders(),
                    s.openOrdersByStatus().stream().map(StatusCountEntry::from).toList(), s.dueToday(),
                    s.dueTomorrow(), new Overdue(s.overdueCount(), overdue, s.overdueCount() > overdue.size()),
                    s.lowStockCount(), s.availableVehicles().stream().map(VehicleEntry::from).toList(),
                    s.unavailableVehicleCount(),
                    new PendingApprovals(s.pendingApprovalCount(), pending, s.pendingApprovalCount() > pending.size()),
                    List.copyOf(refs));
        }
    }

    public record StatusCountEntry(OrderStatus status, String label, long count) {

        static StatusCountEntry from(StatusCount c) {
            return new StatusCountEntry(c.status(), c.statusLabel(), c.count());
        }
    }

    public record Overdue(long count, List<OrderListEntry> items, boolean hasMore) {
    }

    // ---- find_product

    public record FindProductResult(String query, long totalMatches, List<ProductMatch> items, boolean hasMore,
            String message, List<Ref> refs) {
    }

    public record ProductMatch(String sku, String name, String category, long totalQuantity, int reorderLevel,
            boolean belowReorderLevel, List<StockAt> locations) {

        static ProductMatch from(ProductStockView p) {
            return new ProductMatch(p.sku(), p.name(), p.categoryLabel(), p.totalQuantity(), p.reorderLevel(),
                    p.belowReorderLevel(),
                    p.locations().stream().map(l -> new StockAt(l.locationCode(), l.quantity())).toList());
        }
    }

    public record StockAt(String location, int quantity) {
    }

    // ---- list_low_stock

    public record LowStockResult(int totalItems, List<LowStockEntry> items, boolean hasMore) {
    }

    public record LowStockEntry(String sku, String name, String category, long totalQuantity, int reorderLevel,
            long shortage) {

        static LowStockEntry from(LowStockItem i) {
            return new LowStockEntry(i.sku(), i.name(), i.categoryLabel(), i.totalQuantity(), i.reorderLevel(),
                    i.shortage());
        }
    }

    // ---- get_order_status

    public record OrderStatusResult(String orderNo, OrderStatus status, String statusLabel, String priority,
            LocalDate dueDate, boolean overdue, LocalDateTime createdAt, CustomerInfo customer,
            List<OrderLineEntry> lines, double totalWeightKg, double totalVolumeM3,
            CancellationInfo cancellationRequest, String untrustedCustomerNote, List<Ref> refs) {

        static OrderStatusResult from(OrderDetail o, LocalDate today, PendingAction cancellation) {
            var c = o.customer();
            CancellationInfo cancel = cancellation == null ? null : CancellationInfo.from(cancellation);
            List<Ref> refs = cancellation == null || cancellation.getStatus() != ActionStatus.PENDING
                    ? List.of(Ref.order(o.id(), o.orderNo()))
                    : List.of(Ref.order(o.id(), o.orderNo()), Ref.action(cancellation.getId()));
            return new OrderStatusResult(o.orderNo(), o.status(), o.statusLabel(), o.priorityLabel(), o.dueDate(),
                    o.status().isOpen() && o.dueDate().isBefore(today),
                    o.createdAt().truncatedTo(ChronoUnit.MINUTES),
                    new CustomerInfo(c.name(), c.district(), c.city(), c.address()),
                    o.lines().stream().map(l -> new OrderLineEntry(l.sku(), l.productName(), l.quantity())).toList(),
                    o.totalWeightKg(), o.totalVolumeM3(), cancel, o.note(), refs);
        }
    }

    /** Siparişin en son iptal talebi ve durumu (bekliyor, onaylandı, reddedildi, süresi doldu). */
    public record CancellationInfo(long actionId, ActionStatus status, String statusLabel, LocalDateTime requestedAt,
            LocalDateTime decidedAt) {

        static CancellationInfo from(PendingAction a) {
            return new CancellationInfo(a.getId(), a.getStatus(), a.getStatus().label(),
                    a.getCreatedAt().truncatedTo(ChronoUnit.MINUTES),
                    a.getDecidedAt() == null ? null : a.getDecidedAt().truncatedTo(ChronoUnit.MINUTES));
        }
    }

    public record CustomerInfo(String name, String district, String city, String address) {
    }

    public record OrderLineEntry(String sku, String name, int quantity) {
    }

    // ---- search_orders

    public record SearchOrdersResult(Map<String, Object> filters, long totalMatches, List<OrderListEntry> items,
            boolean hasMore, String message, List<Ref> refs) {
    }

    public record OrderListEntry(String orderNo, OrderStatus status, String statusLabel, String priority,
            LocalDate dueDate, String customer, String district, String city) {

        static OrderListEntry from(OrderSummary o) {
            return new OrderListEntry(o.orderNo(), o.status(), o.statusLabel(), o.priorityLabel(), o.dueDate(),
                    o.customerName(), o.district(), o.city());
        }
    }

    // ---- propose_shipment_plan, get_plan

    /**
     * Plan özeti. Farklar ve yüzdeler sunucuda hesaplanmıştır; {@code comparison.summary} aynen aktarılabilir.
     * Durak/koordinat ayrıntısı modele verilmez; web arayüzü {@code refs} ile planı haritada çizer.
     */
    public record PlanResult(String status, Long actionId, long planId, PlanStatus planStatus,
            String planStatusLabel, String approvedBy, LocalDate deliveryDate,
            List<String> cities, int orderCount, int stopCount, int vehicleCount, double totalKm,
            double avgWeightUtilizationPct, double avgVolumeUtilizationPct, PlanComparisonEntry comparison,
            List<RouteEntry> vehicles, DroppedSummary dropped, String message, List<Ref> refs) {

        /**
         * @param proposal öneri sonucu mu? Öyleyse {@code status = PENDING_APPROVAL}; {@code get_plan}'da boştur
         *                 (planın kendi durumu {@code planStatus}'tadır).
         */
        static PlanResult from(PlanDetail p, boolean proposal, String message) {
            PlanMetrics m = p.metrics();
            List<Ref> refs = p.actionId() != null && p.status() == PlanStatus.PROPOSED
                    ? List.of(Ref.plan(p.id()), Ref.action(p.actionId()))
                    : List.of(Ref.plan(p.id()));
            Comparison c = p.comparison();
            List<DroppedEntry> dropped = p.droppedOrders().stream()
                    .map(d -> new DroppedEntry(d.orderNo(), d.reasonLabel())).toList();
            return new PlanResult(proposal ? PENDING_APPROVAL : null, p.actionId(), p.id(), p.status(),
                    p.statusLabel(), p.approvedBy(), p.deliveryDate(), p.cities(), p.orderCount(),
                    p.stopCount(), m.vehicleCount(), m.totalKm(), percent(m.avgWeightUtilization()),
                    percent(m.avgVolumeUtilization()),
                    new PlanComparisonEntry(c.baselineVehicleCount(), c.baselineTotalKm(), c.vehicleCountDiff(),
                            c.totalKmDiffPercent(), c.summary()),
                    p.shipments().stream().map(RouteEntry::from).toList(),
                    new DroppedSummary(dropped.size(), dropped.stream().limit(McpToolRunner.MAX_ITEMS).toList(),
                            dropped.size() > McpToolRunner.MAX_ITEMS),
                    message, refs);
        }

        private static double percent(double ratio) {
            return Math.round(ratio * 1000) / 10.0;
        }
    }

    public record PlanComparisonEntry(int baselineVehicleCount, double baselineTotalKm, int vehicleCountDiff,
            Double totalKmDiffPercent, String summary) {
    }

    /** Bir aracın seferi; {@code districts} uğranan ilçeler, rota sırasıyla (art arda tekrarlar birleşik). */
    public record RouteEntry(String plate, String type, int stopCount, int orderCount, double distanceKm,
            double weightUtilizationPct, double volumeUtilizationPct, List<String> districts) {

        static RouteEntry from(ShipmentView s) {
            List<String> districts = new ArrayList<>();
            for (var stop : s.stops()) {
                if (districts.isEmpty() || !districts.getLast().equals(stop.district())) {
                    districts.add(stop.district());
                }
            }
            return new RouteEntry(s.vehicle().plate(), s.vehicle().typeLabel(), s.stopCount(), s.orderCount(),
                    s.distanceKm(), s.weightUtilizationPct(), s.volumeUtilizationPct(), districts);
        }
    }

    public record DroppedSummary(int count, List<DroppedEntry> items, boolean hasMore) {
    }

    public record DroppedEntry(String orderNo, String reason) {
    }

    /** Planlanacak sipariş bulunamadığında; plan kaydedilmez. */
    public record NoPlanResult(String status, List<String> cities, LocalDate deliveryDate, int candidateOrders,
            int insufficientStockOrders, String message) {

        static NoPlanResult from(PlanProposal p) {
            String message = p.candidateOrders() == 0
                    ? "Bu şehirler için teslim tarihi %s veya öncesi olan yeni sipariş yok; plan oluşturulmadı."
                            .formatted(p.deliveryDate())
                    : "%d aday siparişin hiçbiri için yeterli stok yok; plan oluşturulmadı."
                            .formatted(p.candidateOrders());
            return new NoPlanResult("NO_ORDERS", p.cities(), p.deliveryDate(), p.candidateOrders(),
                    p.insufficientStockOrders(), message);
        }
    }

    // ---- get_my_pick_tasks, complete_pick_task

    /**
     * Toplayıcının bitmemiş listeleri ve sıradaki görevleri (liste içinde optimize edilmiş sırayla).
     *
     * @param totalTodo tüm bekleyen görev sayısı; {@code tasks} bunun en fazla 20'sidir
     */
    public record MyPickTasksResult(long totalTodo, List<PickListEntry> lists, List<PickTaskEntry> tasks,
            boolean hasMore, String message, List<Ref> refs) {

        static MyPickTasksResult from(MyPickTasks t) {
            List<PickListSummary> shown = t.lists().stream().limit(McpToolRunner.MAX_ITEMS).toList();
            String message = t.totalTodo() == 0 ? "Size atanmış bekleyen toplama görevi yok." : null;
            return new MyPickTasksResult(t.totalTodo(), shown.stream().map(PickListEntry::from).toList(),
                    t.tasks().stream().map(PickTaskEntry::from).toList(), t.totalTodo() > t.tasks().size(), message,
                    shown.stream().map(l -> Ref.pickList(l.id())).toList());
        }
    }

    /** Toplama listesi: sefer aracı, ilerleme ve optimize edilmiş rotanın yürüme mesafesi. */
    public record PickListEntry(long pickListId, String vehicle, LocalDate deliveryDate, String status,
            int taskCount, int doneCount, int remainingCount, double walkingDistanceM) {

        static PickListEntry from(PickListSummary l) {
            return new PickListEntry(l.id(), l.vehiclePlate(), l.deliveryDate(), l.statusLabel(), l.taskCount(),
                    l.doneCount(), l.remainingCount(), Math.round(l.walkingDistanceM() * 10) / 10.0);
        }
    }

    /** Görev: {@code location} rafından {@code quantity} adet {@code sku} topla. {@code taskId} tamamlamak içindir. */
    public record PickTaskEntry(long taskId, long pickListId, int sequence, String location, String sku,
            String product, int quantity, String orderNo, String status) {

        static PickTaskEntry from(PickTaskView t) {
            return new PickTaskEntry(t.taskId(), t.pickListId(), t.sequence(), t.locationCode(), t.sku(),
                    t.productName(), t.quantity(), t.orderNo(), t.statusLabel());
        }
    }

    /** Tamamlanan görev, siparişin yeni durumu ve sıradaki görev. */
    public record CompletedTaskResult(String status, PickTaskEntry completed, OrderStatus orderStatus,
            String orderStatusLabel, PickListEntry list, PickTaskEntry next, long remainingTodo, String message,
            List<Ref> refs) {

        static CompletedTaskResult from(CompletedTask c) {
            PickTaskView next = c.next();
            String message = next == null
                    ? "Görev tamamlandı. Size atanmış başka bekleyen görev yok."
                    : "Görev tamamlandı. Sıradaki görev #%d: %s rafından %d adet %s.".formatted(next.taskId(),
                            next.locationCode(), next.quantity(), next.sku());
            return new CompletedTaskResult("COMPLETED", PickTaskEntry.from(c.task()), c.orderStatus(),
                    c.orderStatus().label(), PickListEntry.from(c.list()),
                    next == null ? null : PickTaskEntry.from(next), c.remainingTodo(), message,
                    List.of(Ref.pickList(c.list().id()), Ref.order(c.orderId(), c.task().orderNo())));
        }
    }

    // ---- list_vehicles

    public record VehiclesResult(int totalItems, List<VehicleEntry> items, boolean hasMore, List<Ref> refs) {
    }

    public record VehicleEntry(String plate, String type, double maxWeightKg, double maxVolumeM3,
            VehicleStatus status, String statusLabel) {

        static VehicleEntry from(VehicleView v) {
            return new VehicleEntry(v.plate(), v.typeLabel(), v.maxWeightKg(), v.maxVolumeM3(), v.status(),
                    v.statusLabel());
        }
    }
}
