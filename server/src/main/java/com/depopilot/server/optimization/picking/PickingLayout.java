package com.depopilot.server.optimization.picking;

/**
 * Toplama rotası için depo geometrisi (metre). Koridorlar y ekseni boyuncadır; koridorlar arasına yalnızca ön
 * ({@code frontY}) veya arka ({@code backY}) çapraz koridordan geçilir. Paketleme istasyonu ön çapraz koridorda,
 * {@code (stationX, frontY)} noktasındadır.
 */
public record PickingLayout(double frontY, double backY, double stationX) {

    public PickingLayout {
        if (!(backY > frontY)) {
            throw new IllegalArgumentException("Arka çapraz koridor ön koridorun gerisinde olmalı");
        }
    }

    /** Bir koridoru baştan sona geçme mesafesi. */
    public double aisleLength() {
        return backY - frontY;
    }

    /**
     * Koridor duyarlı yürüme mesafesi (spec 7.3): aynı koridorda {@code |y1 − y2|}; farklı koridorda
     * {@code |x1 − x2|} + ön ya da arka uçtan dolaşmanın kısası.
     */
    public double distance(PickPoint a, PickPoint b) {
        if (a.aisle() == b.aisle()) {
            return Math.abs(a.y() - b.y());
        }
        return Math.abs(a.x() - b.x()) + detour(a.y(), b.y());
    }

    /** Paketleme istasyonu ile bir raf arasındaki mesafe (istasyon ön çapraz koridordadır). */
    public double distanceFromStation(PickPoint p) {
        return Math.abs(p.x() - stationX) + detour(p.y(), frontY);
    }

    private double detour(double y1, double y2) {
        double viaFront = (y1 - frontY) + (y2 - frontY);
        double viaBack = (backY - y1) + (backY - y2);
        return Math.min(viaFront, viaBack);
    }
}
