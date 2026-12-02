package com.depopilot.server.order;

import com.depopilot.server.customer.CustomerView;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class OrderViews {

    private OrderViews() {
    }

    public record OrderSummary(Long id, String orderNo, OrderStatus status, String statusLabel,
            OrderPriority priority, String priorityLabel, LocalDate dueDate, LocalDateTime createdAt, Long customerId,
            String customerName, String city, String district) {

        public static OrderSummary from(CustomerOrder o) {
            var c = o.getCustomer();
            return new OrderSummary(o.getId(), o.getOrderNo(), o.getStatus(), o.getStatus().label(), o.getPriority(),
                    o.getPriority().label(), o.getDueDate(), o.getCreatedAt(), c.getId(), c.getName(), c.getCity(),
                    c.getDistrict());
        }
    }

    public record OrderLineView(String sku, String productName, int quantity, double weightKg, double volumeM3) {

        static OrderLineView from(OrderLine l) {
            return new OrderLineView(l.getProduct().getSku(), l.getProduct().getName(), l.getQuantity(),
                    round(l.weightKg()), round(l.volumeM3()));
        }
    }

    public record OrderDetail(Long id, String orderNo, OrderStatus status, String statusLabel,
            OrderPriority priority, String priorityLabel, LocalDate dueDate, LocalDateTime createdAt,
            CustomerView customer, String note, List<OrderLineView> lines, double totalWeightKg,
            double totalVolumeM3) {

        public static OrderDetail from(CustomerOrder o) {
            return new OrderDetail(o.getId(), o.getOrderNo(), o.getStatus(), o.getStatus().label(), o.getPriority(),
                    o.getPriority().label(), o.getDueDate(), o.getCreatedAt(), CustomerView.from(o.getCustomer()),
                    o.getNote(), o.getLines().stream().map(OrderLineView::from).toList(), round(o.totalWeightKg()),
                    round(o.totalVolumeM3()));
        }
    }

    /** Ağırlık/hacim gösterimini 3 ondalığa yuvarlar (kayan nokta gürültüsünü gizler). */
    static double round(double value) {
        return Math.round(value * 1000d) / 1000d;
    }
}
