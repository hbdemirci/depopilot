package com.depopilot.server.optimization.picking;

import java.util.List;

/**
 * Toplama sırası ve paketleme istasyonundan çıkıp ona dönüş dahil yürüme mesafesi.
 *
 * @param sequence {@link PickPoint#id()} değerleri, toplanma sırasıyla
 */
public record PickRoute(PickRouteMethod method, List<Long> sequence, double distanceM) {

    public PickRoute {
        sequence = List.copyOf(sequence);
    }
}
