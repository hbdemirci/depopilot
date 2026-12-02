package com.depopilot.server.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "product")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 32)
    private String sku;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ProductCategory category;

    @Column(name = "weight_kg", nullable = false)
    private double weightKg;

    @Column(name = "volume_m3", nullable = false)
    private double volumeM3;

    @Column(name = "reorder_level", nullable = false)
    private int reorderLevel;

    protected Product() {
    }

    public Product(String sku, String name, ProductCategory category, double weightKg, double volumeM3,
            int reorderLevel) {
        this.sku = sku;
        this.name = name;
        this.category = category;
        this.weightKg = weightKg;
        this.volumeM3 = volumeM3;
        this.reorderLevel = reorderLevel;
    }

    public Long getId() {
        return id;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public ProductCategory getCategory() {
        return category;
    }

    public double getWeightKg() {
        return weightKg;
    }

    public double getVolumeM3() {
        return volumeM3;
    }

    public int getReorderLevel() {
        return reorderLevel;
    }
}
