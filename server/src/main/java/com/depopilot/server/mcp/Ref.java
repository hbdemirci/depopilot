package com.depopilot.server.mcp;

/**
 * Tool sonucundaki kayıt referansı. Web arayüzü bunlarla harita ve kart çizer.
 * {@code id} veritabanı kimliği, {@code key} REST'te kullanılan iş anahtarıdır (sipariş no, SKU, plaka).
 */
public record Ref(Type type, long id, String key) {

    public enum Type {
        ORDER,
        PRODUCT,
        VEHICLE,
        SHIPMENT_PLAN,
        PENDING_ACTION,
        PICK_LIST
    }

    public static Ref order(long id, String orderNo) {
        return new Ref(Type.ORDER, id, orderNo);
    }

    public static Ref product(long id, String sku) {
        return new Ref(Type.PRODUCT, id, sku);
    }

    public static Ref vehicle(long id, String plate) {
        return new Ref(Type.VEHICLE, id, plate);
    }

    /** Planın iş anahtarı yoktur; {@code key} yazılmaz. */
    public static Ref plan(long id) {
        return new Ref(Type.SHIPMENT_PLAN, id, null);
    }

    /** Onay talebi; web arayüzü onay kartını bununla gösterir. */
    public static Ref action(long id) {
        return new Ref(Type.PENDING_ACTION, id, null);
    }

    public static Ref pickList(long id) {
        return new Ref(Type.PICK_LIST, id, null);
    }
}
