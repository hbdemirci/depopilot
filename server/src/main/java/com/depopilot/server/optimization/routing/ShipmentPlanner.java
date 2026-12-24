package com.depopilot.server.optimization.routing;

import com.depopilot.server.optimization.geo.DistanceCalculator;
import com.depopilot.server.optimization.geo.RoadDistances;
import java.util.Objects;

/**
 * Sevkiyat planlama girişi. Saf Java'dır (Spring/JPA yok); aynı girdi ve ayarlarla aynı planı üretir
 * (OR-Tools çözüm sayısı sınırında durduğu sürece; bkz. {@link RoutingSettings#solutionLimit()}).
 * Örnek durumsuzdur ve eşzamanlı kullanılabilir.
 */
public final class ShipmentPlanner {

    private final RoutingSettings settings;
    private final RoadDistances roads;

    /** Yol verisi olmadan: kuş uçuşu mesafe × {@link RoutingSettings#roadFactor()}. */
    public ShipmentPlanner(RoutingSettings settings) {
        this(settings, new DistanceCalculator(settings.roadFactor()));
    }

    public ShipmentPlanner(RoutingSettings settings, RoadDistances roads) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.roads = Objects.requireNonNull(roads, "roads");
    }

    public RoutingPlan baseline(RoutingProblem problem) {
        return BaselinePlanner.solve(new RoutingInstance(problem, settings, roads));
    }

    public RoutingPlan optimize(RoutingProblem problem) {
        return OrToolsPlanner.solve(new RoutingInstance(problem, settings, roads));
    }

    /** İki yöntemi aynı hazırlanmış problem (duraklar, mesafe matrisi) üzerinde çalıştırır. */
    public PlanComparison compare(RoutingProblem problem) {
        RoutingInstance instance = new RoutingInstance(problem, settings, roads);
        return PlanComparison.of(BaselinePlanner.solve(instance), OrToolsPlanner.solve(instance));
    }

    public RoutingSettings settings() {
        return settings;
    }
}
