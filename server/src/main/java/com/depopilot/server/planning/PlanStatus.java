package com.depopilot.server.planning;

import com.depopilot.server.common.Labeled;

/** Sevkiyat planı durumu. Faz 4'te planlar yalnızca PROPOSED olarak oluşur; onay/red Faz 6'da. */
public enum PlanStatus implements Labeled {
    PROPOSED("Önerildi"),
    APPROVED("Onaylandı"),
    REJECTED("Reddedildi"),
    EXPIRED("Süresi doldu");

    private final String label;

    PlanStatus(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
