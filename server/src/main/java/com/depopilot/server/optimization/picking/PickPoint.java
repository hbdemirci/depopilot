package com.depopilot.server.optimization.picking;

/**
 * Toplanacak bir kalemin raf konumu.
 *
 * @param id    çağıranın kimliği (ör. toplama görevi); sıralamada bu kimlikler döner
 * @param aisle koridor indeksi (A = 0); aynı indeksli noktalar aynı koridordadır
 * @param x     koridor ekseninin x konumu, metre
 * @param y     raf konumu (ön çapraz koridordan uzaklık), metre
 */
public record PickPoint(long id, int aisle, double x, double y) {

    public PickPoint {
        if (aisle < 0) {
            throw new IllegalArgumentException("Koridor indeksi negatif olamaz: " + aisle);
        }
    }
}
