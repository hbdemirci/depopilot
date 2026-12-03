package com.depopilot.server.planning;

import com.depopilot.server.customer.Customer;
import com.depopilot.server.fleet.Vehicle;
import com.depopilot.server.order.CustomerOrder;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Planda bir aracın seferi: depodan çıkıp duraklara sırayla uğrar ve depoya döner. */
@Entity
@Table(name = "shipment")
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id")
    private ShipmentPlan plan;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id")
    private Vehicle vehicle;

    @Column(name = "total_weight_kg", nullable = false)
    private double totalWeightKg;

    @Column(name = "total_volume_m3", nullable = false)
    private double totalVolumeM3;

    @Column(name = "distance_km", nullable = false)
    private double distanceKm;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ShipmentStatus status;

    @OneToMany(mappedBy = "shipment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequence")
    private List<ShipmentStop> stops = new ArrayList<>();

    @Column(name = "departed_at")
    private LocalDateTime departedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    protected Shipment() {
    }

    public Shipment(ShipmentPlan plan, Vehicle vehicle, double totalWeightKg, double totalVolumeM3,
            double distanceKm) {
        this.plan = plan;
        this.vehicle = vehicle;
        this.totalWeightKg = totalWeightKg;
        this.totalVolumeM3 = totalVolumeM3;
        this.distanceKm = distanceKm;
        this.status = ShipmentStatus.PLANNED;
    }

    /** Sıradaki durağı ekler (sıra numarası 1'den başlar). */
    public ShipmentStop addStop(Customer customer, List<CustomerOrder> orders) {
        ShipmentStop stop = new ShipmentStop(this, customer, stops.size() + 1, orders);
        stops.add(stop);
        return stop;
    }

    /** Sefer depodan çıktı (teslimat simülasyonu). */
    public void depart(LocalDateTime at) {
        if (status != ShipmentStatus.PLANNED) {
            throw new IllegalStateException("Sefer yola çıkmaya hazır değil: " + id + " (" + status + ")");
        }
        this.status = ShipmentStatus.IN_TRANSIT;
        this.departedAt = at;
    }

    /** Sefer tamamlandı: araç depoya döndü ya da teslim edilecek sipariş kalmadı. */
    public void complete(LocalDateTime at) {
        if (status == ShipmentStatus.COMPLETED) {
            throw new IllegalStateException("Sefer zaten tamamlanmış: " + id);
        }
        this.status = ShipmentStatus.COMPLETED;
        this.completedAt = at;
    }

    /** Seferdeki siparişler, durak sırasıyla. */
    public List<CustomerOrder> orders() {
        return stops.stream().flatMap(st -> st.getOrders().stream()).toList();
    }

    public Long getId() {
        return id;
    }

    public ShipmentPlan getPlan() {
        return plan;
    }

    public Vehicle getVehicle() {
        return vehicle;
    }

    public double getTotalWeightKg() {
        return totalWeightKg;
    }

    public double getTotalVolumeM3() {
        return totalVolumeM3;
    }

    public double getDistanceKm() {
        return distanceKm;
    }

    public ShipmentStatus getStatus() {
        return status;
    }

    public List<ShipmentStop> getStops() {
        return Collections.unmodifiableList(stops);
    }

    public LocalDateTime getDepartedAt() {
        return departedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }
}
