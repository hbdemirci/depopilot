package com.depopilot.server.catalog;

import com.depopilot.server.common.Labeled;

public enum ProductCategory implements Labeled {
    ELECTRONICS("Elektronik"),
    HOME_LIVING("Ev & Yaşam"),
    COSMETICS("Kozmetik"),
    STATIONERY("Kırtasiye"),
    SPORTS("Spor");

    private final String label;

    ProductCategory(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
