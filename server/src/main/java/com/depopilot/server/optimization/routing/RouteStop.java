package com.depopilot.server.optimization.routing;

import com.depopilot.server.optimization.geo.GeoPoint;
import java.util.List;

/** Rotadaki bir durak: bir müşteri ve ona teslim edilecek siparişler. {@code sequence} 1'den başlar. */
public record RouteStop(int sequence, long customerId, GeoPoint location, List<Long> orderIds, double weightKg,
        double volumeM3) {

    public RouteStop {
        orderIds = List.copyOf(orderIds);
    }
}
