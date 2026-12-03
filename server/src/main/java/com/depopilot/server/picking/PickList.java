package com.depopilot.server.picking;

import com.depopilot.server.order.OrderLine;
import com.depopilot.server.planning.Shipment;
import com.depopilot.server.security.AppUser;
import com.depopilot.server.warehouse.Location;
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
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Bir seferin (araç) toplama listesi. Görevler depoda en kısa yürüyüşü veren sırayla numaralanır (spec 7.3: koridor
 * duyarlı en yakın komşu + 2-opt). Liste tek bir toplayıcıya atanır.
 */
@Entity
@Table(name = "pick_list")
public class PickList {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id")
    private Shipment shipment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "picker_id")
    private AppUser picker;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PickListStatus status;

    @Column(name = "walking_distance_m", nullable = false)
    private double walkingDistanceM;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @OneToMany(mappedBy = "pickList", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequence")
    private List<PickTask> tasks = new ArrayList<>();

    protected PickList() {
    }

    PickList(Shipment shipment, AppUser picker, double walkingDistanceM, LocalDateTime createdAt) {
        this.shipment = shipment;
        this.picker = picker;
        this.walkingDistanceM = walkingDistanceM;
        this.createdAt = createdAt;
        this.status = PickListStatus.OPEN;
    }

    /** Sıradaki görevi ekler (sıra numarası 1'den başlar). */
    PickTask addTask(OrderLine line, Location location, int quantity) {
        PickTask task = new PickTask(this, line, location, quantity, tasks.size() + 1);
        tasks.add(task);
        return task;
    }

    /** Görev durumlarına göre liste durumunu günceller. */
    void refreshStatus(LocalDateTime now) {
        boolean anyTodo = tasks.stream().anyMatch(t -> t.getStatus() == PickTaskStatus.TODO);
        boolean anyDone = tasks.stream().anyMatch(t -> t.getStatus() == PickTaskStatus.DONE);
        if (!anyTodo) {
            if (status != PickListStatus.DONE) {
                status = PickListStatus.DONE;
                completedAt = now;
            }
        } else {
            status = anyDone ? PickListStatus.IN_PROGRESS : PickListStatus.OPEN;
            completedAt = null;
        }
    }

    long count(PickTaskStatus taskStatus) {
        return tasks.stream().filter(t -> t.getStatus() == taskStatus).count();
    }

    public Long getId() {
        return id;
    }

    public Shipment getShipment() {
        return shipment;
    }

    public AppUser getPicker() {
        return picker;
    }

    public PickListStatus getStatus() {
        return status;
    }

    public double getWalkingDistanceM() {
        return walkingDistanceM;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public List<PickTask> getTasks() {
        return Collections.unmodifiableList(tasks);
    }
}
