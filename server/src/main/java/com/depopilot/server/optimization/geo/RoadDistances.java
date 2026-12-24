package com.depopilot.server.optimization.geo;

import java.util.List;

/**
 * İki nokta arasındaki yol: uzunluğu ve haritadaki çizgisi. Mesafe yöne bağlı olabilir (tek yönlü yollar), yani
 * {@code roadMeters(a, b)} ile {@code roadMeters(b, a)} farklı çıkabilir.
 *
 * <p>Gerçekleştirmeler durumsuz ve deterministiktir: {@link RoadNetwork} gerçek yol ağında en hızlı yolu bulur,
 * {@link DistanceCalculator} kuş uçuşu mesafeyi bir katsayıyla çarpar.
 */
public interface RoadDistances {

    /** Yol mesafesi, metre. */
    long roadMeters(GeoPoint from, GeoPoint to);

    /** Mesafe matrisi, metre. {@code matrix[i][j]} = {@code points[i]} → {@code points[j]}; köşegen sıfırdır. */
    long[][] matrix(List<GeoPoint> points);

    /** {@code from} ile başlayıp {@code to} ile biten yol çizgisi. */
    List<GeoPoint> path(GeoPoint from, GeoPoint to);
}
