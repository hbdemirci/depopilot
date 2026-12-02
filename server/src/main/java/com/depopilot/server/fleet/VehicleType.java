package com.depopilot.server.fleet;

import com.depopilot.server.common.Labeled;

public enum VehicleType implements Labeled {
    PANELVAN("Panelvan"),
    KAMYONET("Kamyonet"),
    KAMYON("Kamyon");

    private final String label;

    VehicleType(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
