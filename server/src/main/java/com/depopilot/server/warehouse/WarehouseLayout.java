package com.depopilot.server.warehouse;

import java.util.List;
import java.util.stream.IntStream;

/**
 * Depo yerleşimi (metre). Koridorlar A–J, her koridorda 1–20 numaralı raf, raf başına 4 seviye.
 * Koridor ekseni {@code x = indeks × koridorAralığı}, raf {@code y = raf × rafAralığı}.
 * Koridorlara yalnızca ön ({@code y = 0}) veya arka ({@code y = backAisleY}) çapraz koridordan girilir.
 * Paketleme istasyonu ön tarafta, ortadadır.
 */
public record WarehouseLayout(int aisleCount, int baysPerAisle, int levelsPerBay, double aisleSpacingM,
        double baySpacingM) {

    public static final WarehouseLayout DEFAULT = new WarehouseLayout(10, 20, 4, 3.0, 1.2);

    public List<String> aisles() {
        return IntStream.range(0, aisleCount).mapToObj(i -> String.valueOf((char) ('A' + i))).toList();
    }

    public double aisleX(String aisle) {
        return (aisle.charAt(0) - 'A') * aisleSpacingM;
    }

    public double bayY(int bay) {
        return bay * baySpacingM;
    }

    /** Arka çapraz koridorun y konumu (son rafın bir raf ötesi). */
    public double backAisleY() {
        return (baysPerAisle + 1) * baySpacingM;
    }

    public double widthM() {
        return (aisleCount - 1) * aisleSpacingM;
    }

    public double packingStationX() {
        return widthM() / 2;
    }

    public double packingStationY() {
        return 0;
    }

    public int locationCount() {
        return aisleCount * baysPerAisle * levelsPerBay;
    }
}
