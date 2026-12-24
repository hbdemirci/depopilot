package com.depopilot.server.optimization.routing;

import com.depopilot.server.optimization.geo.DistanceCalculator;
import java.time.Duration;
import java.util.Objects;

/**
 * Planlama ayarları.
 *
 * @param roadFactor            yol ağının kapsamadığı yerde kuş uçuşu mesafenin çarpılacağı katsayı
 * @param maxStopsPerRoute      bir aracın bir günde uğrayabileceği en fazla durak (0 = sınırsız). Her iki yöntem uyar.
 * @param fixedCostPerVehicleKm kullanılan en küçük araç için amaç fonksiyonuna eklenen sabit maliyet (km cinsinden);
 *                              en büyük araç bunun iki katını öder
 * @param timeLimit             OR-Tools arama süresi üst sınırı
 * @param solutionLimit         OR-Tools'un üreteceği en fazla çözüm sayısı (0 = yalnızca süre sınırı). Süre yerine
 *                              çözüm sayısında durmak sonucu makinenin hızından bağımsız, deterministik yapar.
 */
public record RoutingSettings(double roadFactor, int maxStopsPerRoute, double fixedCostPerVehicleKm,
        Duration timeLimit, long solutionLimit) {

    public static final RoutingSettings DEFAULTS =
            new RoutingSettings(DistanceCalculator.DEFAULT_ROAD_FACTOR, 30, 50, Duration.ofSeconds(5), 300);

    public RoutingSettings {
        Objects.requireNonNull(timeLimit, "timeLimit");
        if (maxStopsPerRoute < 0 || fixedCostPerVehicleKm < 0 || solutionLimit < 0
                || timeLimit.isNegative() || timeLimit.isZero()) {
            throw new IllegalArgumentException("Geçersiz planlama ayarı");
        }
    }

    public RoutingSettings withSearchLimits(Duration newTimeLimit, long newSolutionLimit) {
        return new RoutingSettings(roadFactor, maxStopsPerRoute, fixedCostPerVehicleKm, newTimeLimit,
                newSolutionLimit);
    }

    public RoutingSettings withMaxStopsPerRoute(int newMaxStops) {
        return new RoutingSettings(roadFactor, newMaxStops, fixedCostPerVehicleKm, timeLimit, solutionLimit);
    }
}
