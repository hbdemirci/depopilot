package com.depopilot.server.optimization.routing;

import java.util.List;

/**
 * Bir planın karşılaştırma metrikleri (spec 7.2). Doluluk oranları kullanılan araçların ortalamasıdır (0..1).
 * {@code solveMs} ölçümdür ve determinizm karşılaştırmalarına girmez.
 */
public record PlanMetrics(int vehicleCount, double totalKm, double avgWeightUtilization, double avgVolumeUtilization,
        int droppedOrderCount, long solveMs) {

    static PlanMetrics of(List<VehicleRoute> routes, int droppedOrderCount, long solveMs) {
        long meters = routes.stream().mapToLong(VehicleRoute::distanceM).sum();
        double weight = routes.stream().mapToDouble(VehicleRoute::weightUtilization).average().orElse(0);
        double volume = routes.stream().mapToDouble(VehicleRoute::volumeUtilization).average().orElse(0);
        return new PlanMetrics(routes.size(), round(meters / 1000.0, 2), round(weight, 4), round(volume, 4),
                droppedOrderCount, solveMs);
    }

    static double round(double value, int decimals) {
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }
}
