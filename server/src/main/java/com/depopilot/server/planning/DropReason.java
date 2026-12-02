package com.depopilot.server.planning;

import com.depopilot.server.common.Labeled;

/** Bir siparişin plana alınamama nedeni. */
public enum DropReason implements Labeled {
    /** Kalemlerinden en az biri için yeterli serbest stok yok. */
    INSUFFICIENT_STOCK("Yetersiz stok"),
    /** Ağırlık, hacim veya durak sınırı nedeniyle hiçbir araca sığmadı. */
    CAPACITY("Araç kapasitesine sığmadı");

    private final String label;

    DropReason(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
