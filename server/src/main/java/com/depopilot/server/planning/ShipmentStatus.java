package com.depopilot.server.planning;

import com.depopilot.server.common.Labeled;

/** Bir aracın plandaki seferinin durumu. */
public enum ShipmentStatus implements Labeled {
    PLANNED("Planlandı"),
    IN_TRANSIT("Yolda"),
    COMPLETED("Tamamlandı");

    private final String label;

    ShipmentStatus(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
