package com.depopilot.server.picking;

/** Bir ürünün bir lokasyondaki toplam miktarı (ör. bekleyen görevlerin ayırdığı). */
public record LocationQuantity(Long productId, Long locationId, Long quantity) {
}
