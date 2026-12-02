package com.depopilot.server.optimization.routing;

/**
 * Aynı girdide basit yöntem ile OR-Tools planının karşılaştırması.
 *
 * @param vehicleCountDiff    optimize − basit araç sayısı (negatif = daha az araç)
 * @param totalKmDiffPercent  (optimize − basit) / basit × 100, bir ondalık; basit plan 0 km ise {@code null}
 */
public record PlanComparison(RoutingPlan baseline, RoutingPlan optimized, int vehicleCountDiff,
        Double totalKmDiffPercent) {

    public static PlanComparison of(RoutingPlan baseline, RoutingPlan optimized) {
        return new PlanComparison(baseline, optimized,
                optimized.metrics().vehicleCount() - baseline.metrics().vehicleCount(),
                totalKmDiffPercent(baseline.metrics(), optimized.metrics()));
    }

    /** (optimize − basit) / basit × 100, bir ondalık; basit plan 0 km ise {@code null}. */
    public static Double totalKmDiffPercent(PlanMetrics baseline, PlanMetrics optimized) {
        double baseKm = baseline.totalKm();
        return baseKm > 0 ? PlanMetrics.round((optimized.totalKm() - baseKm) / baseKm * 100, 1) : null;
    }
}
