package com.depopilot.server.order;

import com.depopilot.server.catalog.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "order_line")
public class OrderLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private CustomerOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id")
    private Product product;

    @Column(nullable = false)
    private int quantity;

    protected OrderLine() {
    }

    OrderLine(CustomerOrder order, Product product, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Sipariş kalemi miktarı pozitif olmalı");
        }
        this.order = order;
        this.product = product;
        this.quantity = quantity;
    }

    public double weightKg() {
        return product.getWeightKg() * quantity;
    }

    public double volumeM3() {
        return product.getVolumeM3() * quantity;
    }

    public Long getId() {
        return id;
    }

    public CustomerOrder getOrder() {
        return order;
    }

    public Product getProduct() {
        return product;
    }

    public int getQuantity() {
        return quantity;
    }
}
