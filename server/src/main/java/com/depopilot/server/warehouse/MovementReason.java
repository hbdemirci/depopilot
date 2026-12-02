package com.depopilot.server.warehouse;

import com.depopilot.server.common.Labeled;

public enum MovementReason implements Labeled {
    INBOUND("Mal kabul"),
    PICK("Toplama"),
    ADJUSTMENT("Stok düzeltme"),
    RETURN("İade");

    private final String label;

    MovementReason(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
