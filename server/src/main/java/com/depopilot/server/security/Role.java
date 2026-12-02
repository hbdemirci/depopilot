package com.depopilot.server.security;

import com.depopilot.server.common.Labeled;

public enum Role implements Labeled {
    MANAGER("Depo müdürü"),
    DISPATCHER("Sevkiyat sorumlusu"),
    PICKER("Toplayıcı"),
    CUSTOMER("Müşteri");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
