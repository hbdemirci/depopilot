package com.depopilot.server.optimization.routing;

/** Sevkiyat planlama yöntemi. */
public enum PlanningMethod {
    /** Karşılaştırma için basit yöntem: öncelik sırasıyla First Fit + en yakın komşu rotası. */
    BASELINE,
    /** OR-Tools CVRP: iki kapasite boyutu, sabit araç maliyeti, bırakma cezası, Guided Local Search. */
    OR_TOOLS
}
