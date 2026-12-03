package com.depopilot.server.picking;

import com.depopilot.server.common.Labeled;

/** Toplama görevinin durumu. CANCELLED: sipariş iptal edildiği için toplanmayacak. */
public enum PickTaskStatus implements Labeled {
    TODO("Bekliyor"),
    DONE("Toplandı"),
    CANCELLED("İptal edildi");

    private final String label;

    PickTaskStatus(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
