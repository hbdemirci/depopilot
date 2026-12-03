package com.depopilot.server.picking;

import com.depopilot.server.order.OrderLine;
import com.depopilot.server.warehouse.Location;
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
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** Bir sipariş kaleminin belirli bir raftan toplanacak miktarı. Kalem birden fazla rafa bölünebilir. */
@Entity
@Table(name = "pick_task")
public class PickTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pick_list_id")
    private PickList pickList;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_line_id")
    private OrderLine orderLine;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id")
    private Location location;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private int sequence;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PickTaskStatus status;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    protected PickTask() {
    }

    PickTask(PickList pickList, OrderLine orderLine, Location location, int quantity, int sequence) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Görev miktarı pozitif olmalı");
        }
        this.pickList = pickList;
        this.orderLine = orderLine;
        this.location = location;
        this.quantity = quantity;
        this.sequence = sequence;
        this.status = PickTaskStatus.TODO;
    }

    void complete(LocalDateTime at) {
        requireTodo();
        this.status = PickTaskStatus.DONE;
        this.completedAt = at;
    }

    void cancel() {
        requireTodo();
        this.status = PickTaskStatus.CANCELLED;
    }

    private void requireTodo() {
        if (status != PickTaskStatus.TODO) {
            throw new IllegalStateException("Görev bekleyen durumda değil: " + id + " (" + status + ")");
        }
    }

    public Long getId() {
        return id;
    }

    public PickList getPickList() {
        return pickList;
    }

    public OrderLine getOrderLine() {
        return orderLine;
    }

    public Location getLocation() {
        return location;
    }

    public int getQuantity() {
        return quantity;
    }

    public int getSequence() {
        return sequence;
    }

    public PickTaskStatus getStatus() {
        return status;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }
}
