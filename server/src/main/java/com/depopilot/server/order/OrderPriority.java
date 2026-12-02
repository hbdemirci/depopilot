package com.depopilot.server.order;

import com.depopilot.server.common.Labeled;

public enum OrderPriority implements Labeled {
    NORMAL("Normal"),
    EXPRESS("Ekspres");

    private final String label;

    OrderPriority(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
