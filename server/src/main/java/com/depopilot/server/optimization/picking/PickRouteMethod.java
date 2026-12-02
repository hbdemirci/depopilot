package com.depopilot.server.optimization.picking;

/** Depo içi toplama sıralama yöntemleri (spec 7.3). */
public enum PickRouteMethod {
    /** Kalemlerin giriş sırası (karşılaştırma tabanı). */
    ENTRY_ORDER,
    /** Toplama yapılacak her koridor baştan sona, yön değiştirerek geçilir. */
    S_SHAPE,
    /** Koridor duyarlı mesafeyle en yakın komşu, ardından 2-opt iyileştirmesi. Plan onayında kullanılır. */
    NEAREST_NEIGHBOR_2OPT
}
