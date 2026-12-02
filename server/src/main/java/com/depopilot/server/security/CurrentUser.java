package com.depopilot.server.security;

import java.util.Objects;

/** İsteği yapan kullanıcı. CUSTOMER rolünde {@code customerId} doludur, diğer rollerde boştur. */
public record CurrentUser(String username, Role role, Long customerId) {

    /**
     * Kimlik doğrulaması henüz olmayan yerel geliştirme kullanıcısı (Faz 3, yalnızca {@code local} profili).
     * Faz 5'te JWT'den gelen kullanıcı ile değiştirilir.
     */
    public static final CurrentUser LOCAL_DEVELOPER = new CurrentUser("local", Role.MANAGER, null);

    public CurrentUser {
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(role, "role");
        if ((role == Role.CUSTOMER) != (customerId != null)) {
            throw new IllegalArgumentException("Yalnızca CUSTOMER rolündeki kullanıcı bir müşteriye bağlanabilir");
        }
    }

    public static CurrentUser customer(String username, long customerId) {
        return new CurrentUser(username, Role.CUSTOMER, customerId);
    }

    public boolean isCustomer() {
        return role == Role.CUSTOMER;
    }
}
