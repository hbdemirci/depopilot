package com.depopilot.assistant.mcp;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Sohbet yanıtının eki: bir tool sonucunun {@code refs} alanındaki kayıt referansı (sunucudaki {@code Ref}). Web
 * arayüzü bunlarla harita, plan ve onay kartı çizer (spec 11, 12/Faz 8).
 *
 * @param type {@code SHIPMENT_PLAN}, {@code PENDING_ACTION}, {@code ORDER}, {@code PRODUCT}, {@code VEHICLE},
 *     {@code PICK_LIST}
 * @param id veritabanı kimliği
 * @param key varsa iş anahtarı (sipariş no, SKU, plaka)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Attachment(String type, long id, @Nullable String key) {
}
