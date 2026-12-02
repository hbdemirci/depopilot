package com.depopilot.server.mcp;

import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.fleet.VehicleView;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.order.OrderViews.OrderDetail;
import com.depopilot.server.order.OrderViews.OrderSummary;
import com.depopilot.server.order.StatusCount;
import com.depopilot.server.summary.DailySummary;
import com.depopilot.server.warehouse.WarehouseViews.LowStockItem;
import com.depopilot.server.warehouse.WarehouseViews.ProductStockView;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/**
 * MCP tool sonuçlarının kompakt biçimleri. Modelin ihtiyacı olmayan alanlar (koordinat, iç kimlikler)
 * çıkarılır; kimlikler yalnızca {@code refs} içinde taşınır. Müşteri serbest metni yalnızca
 * {@code untrustedCustomerNote} alanında döner.
 */
public final class McpViews {

    private McpViews() {
    }

    // ---- get_daily_summary

    public record DailySummaryResult(LocalDate date, LocalDateTime now, long openOrders,
            List<StatusCountEntry> openOrdersByStatus, long dueToday, long dueTomorrow, Overdue overdue,
            int lowStockCount, List<VehicleEntry> availableVehicles, int unavailableVehicleCount, List<Ref> refs) {

        static DailySummaryResult from(DailySummary s) {
            List<OrderListEntry> overdue = s.overdueOrders().stream().map(OrderListEntry::from).toList();
            return new DailySummaryResult(s.date(), s.generatedAt(), s.openOrders(),
                    s.openOrdersByStatus().stream().map(StatusCountEntry::from).toList(), s.dueToday(),
                    s.dueTomorrow(), new Overdue(s.overdueCount(), overdue, s.overdueCount() > overdue.size()),
                    s.lowStockCount(), s.availableVehicles().stream().map(VehicleEntry::from).toList(),
                    s.unavailableVehicleCount(),
                    s.overdueOrders().stream().map(o -> Ref.order(o.id(), o.orderNo())).toList());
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
            List<OrderLineEntry> lines, double totalWeightKg, double totalVolumeM3, String untrustedCustomerNote,
            List<Ref> refs) {

        static OrderStatusResult from(OrderDetail o, LocalDate today) {
            var c = o.customer();
            return new OrderStatusResult(o.orderNo(), o.status(), o.statusLabel(), o.priorityLabel(), o.dueDate(),
                    o.status().isOpen() && o.dueDate().isBefore(today),
                    o.createdAt().truncatedTo(ChronoUnit.MINUTES),
                    new CustomerInfo(c.name(), c.district(), c.city(), c.address()),
                    o.lines().stream().map(l -> new OrderLineEntry(l.sku(), l.productName(), l.quantity())).toList(),
                    o.totalWeightKg(), o.totalVolumeM3(), o.note(), List.of(Ref.order(o.id(), o.orderNo())));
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
