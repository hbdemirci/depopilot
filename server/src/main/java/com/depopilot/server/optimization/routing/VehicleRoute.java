package com.depopilot.server.optimization.routing;

import java.util.List;

/**
 * Bir aracın rotası: depodan çıkıp duraklara sırayla uğrar ve depoya döner.
 *
 * @param distanceM         dönüş dahil toplam yol, metre
 * @param weightUtilization yük / ağırlık kapasitesi (0..1)
 * @param volumeUtilization hacim / hacim kapasitesi (0..1)
 */
public record VehicleRoute(long vehicleId, List<RouteStop> stops, double weightKg, double volumeM3, long distanceM,
        double weightUtilization, double volumeUtilization) {

    public VehicleRoute {
        stops = List.copyOf(stops);
    }

    public int orderCount() {
        return stops.stream().mapToInt(s -> s.orderIds().size()).sum();
    }
}
