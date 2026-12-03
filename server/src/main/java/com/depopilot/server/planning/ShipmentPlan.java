package com.depopilot.server.planning;

import com.depopilot.server.optimization.routing.PlanMetrics;
import com.depopilot.server.order.CustomerOrder;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Sevkiyat planı: araç başına sefer ({@link Shipment}) ve sıralı duraklar. OR-Tools ve basit yöntem metrikleri
 * ile plana alınamayan siparişler plan anındaki görüntü olarak JSON saklanır.
 */
@Entity
@Table(name = "shipment_plan")
public class ShipmentPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "delivery_date", nullable = false)
    private LocalDate deliveryDate;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<String> cities;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PlanStatus status;

    @Column(name = "created_by", nullable = false, length = 64)
    private String createdBy;

    @Column(name = "approved_by", length = 64)
    private String approvedBy;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private PlanMetrics metrics;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "baseline_metrics", nullable = false)
    private PlanMetrics baselineMetrics;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "dropped_orders", nullable = false)
    private List<DroppedOrder> droppedOrders;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<Shipment> shipments = new ArrayList<>();

    protected ShipmentPlan() {
    }

    public ShipmentPlan(LocalDate deliveryDate, List<String> cities, String createdBy, PlanMetrics metrics,
            PlanMetrics baselineMetrics, List<DroppedOrder> droppedOrders, LocalDateTime createdAt) {
        this.deliveryDate = deliveryDate;
        this.cities = List.copyOf(cities);
        this.status = PlanStatus.PROPOSED;
        this.createdBy = createdBy;
        this.metrics = metrics;
        this.baselineMetrics = baselineMetrics;
        this.droppedOrders = List.copyOf(droppedOrders);
        this.createdAt = createdAt;
    }

    public Shipment addShipment(Shipment shipment) {
        shipments.add(shipment);
        return shipment;
    }

    /** Öneriyi onaylar. Siparişlerin ve araçların uygunluğu çağıran tarafta doğrulanır. */
    void approve(String approvedBy) {
        requireProposed();
        this.status = PlanStatus.APPROVED;
        this.approvedBy = approvedBy;
    }

    /** Öneri onaylanmadan kapandı (reddedildi ya da süresi doldu). */
    void close(PlanStatus target) {
        if (target != PlanStatus.REJECTED && target != PlanStatus.EXPIRED) {
            throw new IllegalArgumentException("Plan yalnızca reddedilerek ya da süresi dolarak kapanır: " + target);
        }
        requireProposed();
        this.status = target;
    }

    private void requireProposed() {
        if (status != PlanStatus.PROPOSED) {
            throw new IllegalStateException("Plan önerilmiş durumda değil: " + id + " (" + status + ")");
        }
    }

    /** Plandaki tüm siparişler, sefer ve durak sırasıyla. */
    public List<CustomerOrder> orders() {
        return shipments.stream().flatMap(s -> s.orders().stream()).toList();
    }

    public Long getId() {
        return id;
    }

    public LocalDate getDeliveryDate() {
        return deliveryDate;
    }

    public List<String> getCities() {
        return Collections.unmodifiableList(cities);
    }

    public PlanStatus getStatus() {
        return status;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public String getApprovedBy() {
        return approvedBy;
    }

    public PlanMetrics getMetrics() {
        return metrics;
    }

    public PlanMetrics getBaselineMetrics() {
        return baselineMetrics;
    }

    public List<DroppedOrder> getDroppedOrders() {
        return Collections.unmodifiableList(droppedOrders);
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public List<Shipment> getShipments() {
        return Collections.unmodifiableList(shipments);
    }
}
