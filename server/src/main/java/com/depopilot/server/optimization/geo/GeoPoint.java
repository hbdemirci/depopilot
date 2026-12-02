package com.depopilot.server.optimization.geo;

/** Enlem/boylam (derece, WGS84). */
public record GeoPoint(double lat, double lon) {

    public GeoPoint {
        if (!(lat >= -90 && lat <= 90) || !(lon >= -180 && lon <= 180)) {
            throw new IllegalArgumentException("Geçersiz koordinat: " + lat + ", " + lon);
        }
    }
}
