package com.depopilot.server.picking;

import com.depopilot.server.common.Labeled;

/** Toplama listesinin durumu: ilk görev tamamlanınca IN_PROGRESS, bekleyen görev kalmayınca DONE. */
public enum PickListStatus implements Labeled {
    OPEN("Açık"),
    IN_PROGRESS("Toplanıyor"),
    DONE("Tamamlandı");

    private final String label;

    PickListStatus(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
