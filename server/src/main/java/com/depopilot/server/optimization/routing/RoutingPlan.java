package com.depopilot.server.optimization.routing;

import java.util.List;

/**
 * Planlama sonucu. Her sipariş ya tam olarak bir rotadadır ya da {@code droppedOrderIds} içindedir.
 * Rotalar yalnızca kullanılan araçları içerir ve girdi araç sırasındadır.
 */
public record RoutingPlan(PlanningMethod method, List<VehicleRoute> routes, List<Long> droppedOrderIds,
        PlanMetrics metrics) {

    public RoutingPlan {
        routes = List.copyOf(routes);
        droppedOrderIds = List.copyOf(droppedOrderIds);
    }
}
