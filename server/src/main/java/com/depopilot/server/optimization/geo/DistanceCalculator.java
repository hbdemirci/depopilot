package com.depopilot.server.optimization.geo;

import java.util.List;

/**
 * Karayolu mesafesi yaklaşımı: büyük çember (Haversine) mesafesi × yol katsayısı. Yol ağının kapsamadığı yerlerde
 * ({@link RoadNetwork}) ve yol verisi yapılandırılmadığında kullanılır.
 */
public final class DistanceCalculator implements RoadDistances {

    /** Spec 7.1: düz çizgi mesafesini karayoluna çeviren katsayı. */
    public static final double DEFAULT_ROAD_FACTOR = 1.3;

    private static final double EARTH_RADIUS_M = 6_371_008.8;

    private final double roadFactor;

    public DistanceCalculator(double roadFactor) {
        if (!(roadFactor >= 1.0)) {
            throw new IllegalArgumentException("Yol katsayısı en az 1 olmalı: " + roadFactor);
        }
        this.roadFactor = roadFactor;
    }

    public static double haversineMeters(GeoPoint a, GeoPoint b) {
        double dLat = Math.toRadians(b.lat() - a.lat());
        double dLon = Math.toRadians(b.lon() - a.lon());
        double h = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(a.lat())) * Math.cos(Math.toRadians(b.lat())) * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }

    /** Yol mesafesi, metre (yuvarlanmış). */
    @Override
    public long roadMeters(GeoPoint a, GeoPoint b) {
        return Math.round(haversineMeters(a, b) * roadFactor);
    }

    /** Bu yaklaşımda matris simetriktir. */
    @Override
    public long[][] matrix(List<GeoPoint> points) {
        int n = points.size();
        long[][] matrix = new long[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                long d = roadMeters(points.get(i), points.get(j));
                matrix[i][j] = d;
                matrix[j][i] = d;
            }
        }
        return matrix;
    }

    /** Düz çizgi. */
    @Override
    public List<GeoPoint> path(GeoPoint from, GeoPoint to) {
        return List.of(from, to);
    }

    public double roadFactor() {
        return roadFactor;
    }
}
