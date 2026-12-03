package com.depopilot.server.planning;

import com.depopilot.server.common.Labeled;

/** Sevkiyat planı durumu: öneri PROPOSED oluşur; onay talebinin kararıyla APPROVED, REJECTED ya da EXPIRED olur. */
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
