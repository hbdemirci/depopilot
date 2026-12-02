package com.depopilot.server.fleet;

import com.depopilot.server.common.Labeled;

public enum VehicleStatus implements Labeled {
    AVAILABLE("Müsait"),
    ON_ROUTE("Yolda"),
    MAINTENANCE("Bakımda");

    private final String label;

    VehicleStatus(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
