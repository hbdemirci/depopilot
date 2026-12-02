package com.depopilot.server.optimization.routing;

import com.depopilot.server.optimization.geo.GeoPoint;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Sevkiyat planlama girdisi. Tüm araçlar {@code depot}'tan çıkar ve oraya döner.
 * {@code vehicles} sırası anlamlıdır: basit yöntem (First Fit) araçları bu sırayla dener.
 */
public record RoutingProblem(GeoPoint depot, List<DeliveryOrder> orders, List<VehicleCapacity> vehicles) {

    public RoutingProblem {
        Objects.requireNonNull(depot, "depot");
        orders = List.copyOf(orders);
        vehicles = List.copyOf(vehicles);
        Set<Long> orderIds = new HashSet<>();
        Map<Long, GeoPoint> customerLocations = new HashMap<>();
        for (DeliveryOrder order : orders) {
            if (!orderIds.add(order.orderId())) {
                throw new IllegalArgumentException("Aynı sipariş iki kez verildi: " + order.orderId());
            }
            GeoPoint known = customerLocations.putIfAbsent(order.customerId(), order.location());
            if (known != null && !known.equals(order.location())) {
                throw new IllegalArgumentException("Müşterinin siparişleri farklı konumlarda: " + order.customerId());
            }
        }
        Set<Long> vehicleIds = new HashSet<>();
        for (VehicleCapacity vehicle : vehicles) {
            if (!vehicleIds.add(vehicle.vehicleId())) {
                throw new IllegalArgumentException("Aynı araç iki kez verildi: " + vehicle.vehicleId());
            }
        }
    }
}
