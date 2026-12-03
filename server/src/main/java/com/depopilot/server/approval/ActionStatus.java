package com.depopilot.server.approval;

import com.depopilot.server.common.Labeled;

/** Onay talebinin durumu. PENDING dışındaki durumlar kesindir; talep yeniden açılmaz. */
public enum ActionStatus implements Labeled {
    PENDING("Onay bekliyor"),
    APPROVED("Onaylandı"),
    REJECTED("Reddedildi"),
    EXPIRED("Süresi doldu");

    private final String label;

    ActionStatus(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
