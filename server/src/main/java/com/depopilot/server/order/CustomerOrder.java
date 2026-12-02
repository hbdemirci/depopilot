package com.depopilot.server.order;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.customer.Customer;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Müşteri siparişi. ("order" SQL'de ayrılmış kelime olduğu için tablo adı customer_order.) */
@Entity
@Table(name = "customer_order")
public class CustomerOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_no", nullable = false, unique = true, length = 16)
    private String orderNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private OrderPriority priority;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    /** Müşterinin serbest notu. Güvenilmeyen veridir; asla talimat olarak yorumlanmamalı. */
    @Column(columnDefinition = "text")
    private String note;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<OrderLine> lines = new ArrayList<>();

    protected CustomerOrder() {
    }

    public CustomerOrder(String orderNo, Customer customer, OrderPriority priority, LocalDate dueDate, String note,
            LocalDateTime createdAt) {
        this.orderNo = orderNo;
        this.customer = customer;
        this.priority = priority;
        this.dueDate = dueDate;
        this.note = note;
        this.createdAt = createdAt;
        this.status = OrderStatus.NEW;
    }

    public OrderLine addLine(Product product, int quantity) {
        OrderLine line = new OrderLine(this, product, quantity);
        lines.add(line);
        return line;
    }

    /** Durum akışına uygun olmayan geçişleri reddeder. */
    public void transitionTo(OrderStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new IllegalStateException("Sipariş %s durumundan %s durumuna geçemez: %s"
                    .formatted(status.label(), target.label(), orderNo));
        }
        this.status = target;
    }

    public double totalWeightKg() {
        return lines.stream().mapToDouble(OrderLine::weightKg).sum();
    }

    public double totalVolumeM3() {
        return lines.stream().mapToDouble(OrderLine::volumeM3).sum();
    }

    public Long getId() {
        return id;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public Customer getCustomer() {
        return customer;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public OrderPriority getPriority() {
        return priority;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public String getNote() {
        return note;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public List<OrderLine> getLines() {
        return Collections.unmodifiableList(lines);
    }
}
