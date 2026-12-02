package com.depopilot.server.planning;

import com.depopilot.server.customer.Customer;
import com.depopilot.server.order.CustomerOrder;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Seferdeki bir durak: bir müşteri ve ona teslim edilecek siparişler. */
@Entity
@Table(name = "shipment_stop")
public class ShipmentStop {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id")
    private Shipment shipment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    @Column(nullable = false)
    private int sequence;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "shipment_stop_order", joinColumns = @JoinColumn(name = "shipment_stop_id"),
            inverseJoinColumns = @JoinColumn(name = "order_id"))
    @OrderBy("id")
    private List<CustomerOrder> orders = new ArrayList<>();

    protected ShipmentStop() {
    }

    ShipmentStop(Shipment shipment, Customer customer, int sequence, List<CustomerOrder> orders) {
        this.shipment = shipment;
        this.customer = customer;
        this.sequence = sequence;
        this.orders = new ArrayList<>(orders);
    }

    public Long getId() {
        return id;
    }

    public Shipment getShipment() {
        return shipment;
    }

    public Customer getCustomer() {
        return customer;
    }

    public int getSequence() {
        return sequence;
    }

    public List<CustomerOrder> getOrders() {
        return Collections.unmodifiableList(orders);
    }
}
