package com.depopilot.server.order;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.catalog.ProductRepository;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.customer.Customer;
import com.depopilot.server.customer.CustomerRepository;
import com.depopilot.server.order.NewOrder.NewOrderLine;
import com.depopilot.server.order.OrderViews.OrderDetail;
import com.depopilot.server.order.OrderViews.OrderSummary;
import com.depopilot.server.security.CurrentUser;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OrderService {

    /** Önce teslim tarihi, aynı gün içinde EXPRESS önce, sonra sipariş no. */
    private static final Sort DEFAULT_SORT = Sort.by("dueDate", "priority", "orderNo");

    private final CustomerOrderRepository orders;
    private final CustomerRepository customers;
    private final ProductRepository products;
    private final Clock clock;

    public OrderService(CustomerOrderRepository orders, CustomerRepository customers, ProductRepository products,
            Clock clock) {
        this.orders = orders;
        this.customers = customers;
        this.products = products;
        this.clock = clock;
    }

    public PageResponse<OrderSummary> search(OrderFilter filter, int page, int size) {
        var result = orders.findAll(filter.toSpecification(), Paging.of(page, size, DEFAULT_SORT));
        return PageResponse.of(result, OrderSummary::from);
    }

    public OrderDetail getByOrderNo(String orderNo) {
        String normalized = normalizeOrderNo(orderNo);
        return orders.findDetailedByOrderNo(normalized)
                .map(OrderDetail::from)
                .orElseThrow(() -> notFound(normalized));
    }

    /**
     * Siparişi, görüntüleyen kullanıcının yetkisine göre döner. CUSTOMER yalnızca kendi siparişini görür;
     * başkasının siparişi için "bulunamadı" denir (siparişin varlığı sızdırılmaz).
     */
    public OrderDetail getVisibleOrder(String orderNo, CurrentUser viewer) {
        OrderDetail order = getByOrderNo(orderNo);
        if (viewer.isCustomer() && !order.customer().id().equals(viewer.customerId())) {
            throw notFound(order.orderNo());
        }
        return order;
    }

    /** Aktif siparişlerin durum dağılımı, akış sırasıyla. */
    public List<StatusCount> openStatusCounts() {
        Map<OrderStatus, Long> counts = new EnumMap<>(OrderStatus.class);
        orders.countByStatusIn(OrderStatus.OPEN).forEach(c -> counts.put(c.status(), c.count()));
        return OrderStatus.OPEN.stream().map(s -> new StatusCount(s, counts.getOrDefault(s, 0L))).toList();
    }

    public long countOpenDueOn(LocalDate date) {
        return orders.countByDueDateAndStatusIn(date, OrderStatus.OPEN);
    }

    /** Teslim tarihi geçmiş aktif siparişler (en eski önce) ve toplam sayıları. */
    public Overdue overdue(LocalDate today, int limit) {
        long total = orders.countByDueDateBeforeAndStatusIn(today, OrderStatus.OPEN);
        List<OrderSummary> items = orders.findByDueDateBeforeAndStatusIn(today, OrderStatus.OPEN,
                        Paging.of(0, limit, DEFAULT_SORT)).stream()
                .map(OrderSummary::from)
                .toList();
        return new Overdue(total, items);
    }

    public record Overdue(long total, List<OrderSummary> items) {
    }

    private static NotFoundException notFound(String orderNo) {
        return new NotFoundException("Sipariş bulunamadı: " + orderNo);
    }

    /** Yeni sipariş oluşturur; numara {@code customer_order_no_seq} sırasından alınır. */
    @Transactional
    public OrderDetail create(NewOrder command) {
        if (command.lines().isEmpty()) {
            throw new IllegalArgumentException("Sipariş en az bir kalem içermeli");
        }
        Customer customer = customers.findById(command.customerId())
                .orElseThrow(() -> new NotFoundException("Müşteri bulunamadı: " + command.customerId()));
        String orderNo = "SP-" + orders.nextOrderNumber();
        CustomerOrder order = new CustomerOrder(orderNo, customer, command.priority(), command.dueDate(),
                command.note(), LocalDateTime.now(clock));
        for (NewOrderLine line : command.lines()) {
            Product product = products.findById(line.productId())
                    .orElseThrow(() -> new NotFoundException("Ürün bulunamadı: " + line.productId()));
            order.addLine(product, line.quantity());
        }
        return OrderDetail.from(orders.save(order));
    }

    /** "sp-10423", " SP-10423 " ve "10423" girdilerini "SP-10423" biçimine getirir. */
    public static String normalizeOrderNo(String orderNo) {
        String trimmed = orderNo.trim().toUpperCase(Locale.ROOT);
        return trimmed.chars().allMatch(Character::isDigit) ? "SP-" + trimmed : trimmed;
    }
}
