package com.depopilot.server.order;

import com.depopilot.server.common.Labeled;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Sipariş durum akışı:
 * <pre>
 * NEW → PLANNED → PICKING → PICKED → LOADED → IN_TRANSIT → DELIVERED
 *   └──────── CANCELLED (LOADED'dan önce) ────────┘
 * </pre>
 */
public enum OrderStatus implements Labeled {
    NEW("Yeni"),
    PLANNED("Planlandı"),
    PICKING("Toplanıyor"),
    PICKED("Toplandı"),
    LOADED("Yüklendi"),
    IN_TRANSIT("Yolda"),
    DELIVERED("Teslim edildi"),
    CANCELLED("İptal edildi");

    /** Aktif (teslim edilmemiş, iptal edilmemiş) durumlar, akış sırasıyla. */
    public static final Set<OrderStatus> OPEN = Collections.unmodifiableSet(
            EnumSet.of(NEW, PLANNED, PICKING, PICKED, LOADED, IN_TRANSIT));

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }

    /** İptal edilebilir durumlar: yüklemeden önceki tüm durumlar. */
    public boolean isCancellable() {
        return this == NEW || this == PLANNED || this == PICKING || this == PICKED;
    }

    /** Henüz teslim edilmemiş ve iptal edilmemiş (aktif) sipariş mi? */
    public boolean isOpen() {
        return this != DELIVERED && this != CANCELLED;
    }

    public boolean canTransitionTo(OrderStatus target) {
        return allowedTargets().contains(target);
    }

    private Set<OrderStatus> allowedTargets() {
        return switch (this) {
            case NEW -> EnumSet.of(PLANNED, CANCELLED);
            // Tek görevli siparişte ilk görev aynı zamanda son görevdir: PLANNED → PICKED
            case PLANNED -> EnumSet.of(PICKING, PICKED, CANCELLED);
            case PICKING -> EnumSet.of(PICKED, CANCELLED);
            case PICKED -> EnumSet.of(LOADED, CANCELLED);
            case LOADED -> EnumSet.of(IN_TRANSIT);
            case IN_TRANSIT -> EnumSet.of(DELIVERED);
            case DELIVERED, CANCELLED -> EnumSet.noneOf(OrderStatus.class);
        };
    }
}
