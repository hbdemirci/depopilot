package com.depopilot.server.approval;

import com.depopilot.server.common.Labeled;

/** Onaya düşen değiştirici işlem türleri (spec 6.3, 10). */
public enum ActionType implements Labeled {
    APPROVE_PLAN("Sevkiyat planı onayı"),
    STOCK_ADJUSTMENT("Stok düzeltme"),
    CANCEL_ORDER("Sipariş iptali");

    private final String label;

    ActionType(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
