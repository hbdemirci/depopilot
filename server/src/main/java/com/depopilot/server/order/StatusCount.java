package com.depopilot.server.order;

/** Bir sipariş durumundaki kayıt sayısı. */
public record StatusCount(OrderStatus status, String statusLabel, long count) {

    /** JPQL constructor expression için. */
    public StatusCount(OrderStatus status, Long count) {
        this(status, status.label(), count);
    }
}
