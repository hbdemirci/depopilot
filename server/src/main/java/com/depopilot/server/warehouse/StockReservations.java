package com.depopilot.server.warehouse;

import java.util.Collection;
import java.util.Map;

/**
 * Raftaki stoğun henüz toplanmamış (onaylı plandaki bekleyen toplama görevleriyle ayrılmış) kısmı. Toplama modülü
 * sağlar; planlama serbest stoğu {@code eldeki − ayrılmış} olarak hesaplar.
 */
public interface StockReservations {

    /** Ürün başına ayrılmış miktar; ayrılmamış ürünler haritada yer almaz. */
    Map<Long, Long> reservedByProduct(Collection<Long> productIds);
}
