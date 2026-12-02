package com.depopilot.server.warehouse;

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

/** Bir ürünün belirli bir lokasyondaki miktarı. (ürün, lokasyon) çifti tekildir. */
@Entity
@Table(name = "stock")
public class Stock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id")
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id")
    private Location location;

    @Column(nullable = false)
    private int quantity;

    protected Stock() {
    }

    public Stock(Product product, Location location, int quantity) {
        if (quantity < 0) {
            throw new IllegalArgumentException("Stok miktarı negatif olamaz");
        }
        this.product = product;
        this.location = location;
        this.quantity = quantity;
    }

    /** Miktarı {@code delta} kadar değiştirir; sonuç negatif olamaz. */
    public void apply(int delta) {
        if (quantity + delta < 0) {
            throw new IllegalArgumentException("Yetersiz stok: %s lokasyonunda %d adet var, %d adet düşülemez"
                    .formatted(location.getCode(), quantity, -delta));
        }
        quantity += delta;
    }

    public Long getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public Location getLocation() {
        return location;
    }

    public int getQuantity() {
        return quantity;
    }
}
