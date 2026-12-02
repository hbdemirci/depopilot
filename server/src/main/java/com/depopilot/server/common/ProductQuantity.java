package com.depopilot.server.common;

/** Ürün başına toplam miktar (stok veya sipariş kalemi toplamı). */
public record ProductQuantity(Long productId, Long quantity) {
}
