package com.depopilot.server.planning;

import com.depopilot.server.optimization.geo.GeoPoint;
import com.depopilot.server.optimization.routing.RoutingSettings;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;

/**
 * Sevkiyat planlama ayarları ({@code depopilot.optimization}). Verilmeyen değerler
 * {@link RoutingSettings#DEFAULTS}'tan gelir.
 *
 * @param depot                 depo konumu (spec 7.1: İzmir Kemalpaşa civarı)
 * @param roadNetwork           gömülü yol ağı dosyası (ADR-013); boşsa mesafeler kuş uçuşu × katsayıdır
 * @param roadFactor            yol ağının kapsamadığı yerde kuş uçuşu mesafenin çarpılacağı katsayı
 * @param maxStopsPerRoute      araç başına günlük en fazla durak (0 = sınırsız)
 * @param fixedCostPerVehicleKm en küçük araç için sabit maliyet (km); en büyük araç iki katı
 * @param timeLimit             OR-Tools süre üst sınırı
 * @param solutionLimit         OR-Tools çözüm sayısı sınırı (deterministik durma noktası)
 */
@ConfigurationProperties("depopilot.optimization")
public record OptimizationProperties(Depot depot, Resource roadNetwork, Double roadFactor,
        Integer maxStopsPerRoute, Double fixedCostPerVehicleKm, Duration timeLimit, Long solutionLimit) {

    public record Depot(double lat, double lon) {
    }

    public OptimizationProperties {
        RoutingSettings d = RoutingSettings.DEFAULTS;
        depot = depot == null ? new Depot(38.43, 27.42) : depot;
        roadFactor = roadFactor == null ? d.roadFactor() : roadFactor;
        maxStopsPerRoute = maxStopsPerRoute == null ? d.maxStopsPerRoute() : maxStopsPerRoute;
        fixedCostPerVehicleKm = fixedCostPerVehicleKm == null ? d.fixedCostPerVehicleKm() : fixedCostPerVehicleKm;
        timeLimit = timeLimit == null ? d.timeLimit() : timeLimit;
        solutionLimit = solutionLimit == null ? d.solutionLimit() : solutionLimit;
    }

    public RoutingSettings routingSettings() {
        return new RoutingSettings(roadFactor, maxStopsPerRoute, fixedCostPerVehicleKm, timeLimit, solutionLimit);
    }

    public GeoPoint depotLocation() {
        return new GeoPoint(depot.lat(), depot.lon());
    }
}
