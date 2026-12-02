package com.depopilot.server.optimization.routing;

import com.depopilot.server.optimization.geo.GeoPoint;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Teslim edilecek tek bir sipariş. Aynı {@code customerId}'ye ait siparişler planlamada tek durakta birleşir;
 * aynı müşterinin siparişleri aynı konumu taşımalıdır.
 *
 * @param express   ekspres öncelikli mi (basit yöntemde önce yerleştirilir, OR-Tools'ta daha yüksek bırakma cezası)
 * @param createdAt oluşturulma zamanı (basit yöntemde yerleştirme sırası)
 */
public record DeliveryOrder(long orderId, long customerId, GeoPoint location, double weightKg, double volumeM3,
        boolean express, LocalDateTime createdAt) {

    public DeliveryOrder {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(createdAt, "createdAt");
        if (!(weightKg >= 0) || !(volumeM3 >= 0)) {
            throw new IllegalArgumentException("Sipariş ağırlığı ve hacmi negatif olamaz: " + orderId);
        }
    }
}
