package com.depopilot.server.optimization.routing;

import java.util.Objects;

/**
 * Sevkiyat planlama girişi. Saf Java'dır (Spring/JPA yok); aynı girdi ve ayarlarla aynı planı üretir
 * (OR-Tools çözüm sayısı sınırında durduğu sürece; bkz. {@link RoutingSettings#solutionLimit()}).
 * Örnek durumsuzdur ve eşzamanlı kullanılabilir.
 */
public final class ShipmentPlanner {

    private final RoutingSettings settings;

    public ShipmentPlanner(RoutingSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    public RoutingPlan baseline(RoutingProblem problem) {
        return BaselinePlanner.solve(new RoutingInstance(problem, settings));
    }

    public RoutingPlan optimize(RoutingProblem problem) {
        return OrToolsPlanner.solve(new RoutingInstance(problem, settings));
    }

    /** İki yöntemi aynı hazırlanmış problem (duraklar, mesafe matrisi) üzerinde çalıştırır. */
    public PlanComparison compare(RoutingProblem problem) {
        RoutingInstance instance = new RoutingInstance(problem, settings);
        return PlanComparison.of(BaselinePlanner.solve(instance), OrToolsPlanner.solve(instance));
    }

    public RoutingSettings settings() {
        return settings;
    }
}
