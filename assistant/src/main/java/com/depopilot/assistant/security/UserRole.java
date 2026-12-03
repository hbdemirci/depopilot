package com.depopilot.assistant.security;

/**
 * Token'daki {@code role} claim'inin değerleri. Yetki kararı asistanda değil sunucudadır; asistan rolü yalnızca
 * token doğrulamada ve system prompt'ta (modelin kullanıcıyı tanıması için) kullanır.
 */
public enum UserRole {

    MANAGER("Depo müdürü"),
    DISPATCHER("Sevkiyat sorumlusu"),
    PICKER("Toplayıcı"),
    CUSTOMER("Müşteri");

    private final String label;

    UserRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static boolean isKnown(Object value) {
        if (!(value instanceof String s)) {
            return false;
        }
        for (UserRole role : values()) {
            if (role.name().equals(s)) {
                return true;
            }
        }
        return false;
    }
}
