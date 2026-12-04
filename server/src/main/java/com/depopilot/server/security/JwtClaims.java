package com.depopilot.server.security;

import org.springframework.security.oauth2.jwt.Jwt;

/** Token claim adları ve token → {@link CurrentUser} dönüşümü. */
public final class JwtClaims {

    /** Tek rol, ör. {@code MANAGER}. Spring Security yetkisi {@code ROLE_MANAGER} olarak türetilir. */
    public static final String ROLE = "role";

    /** Yalnızca CUSTOMER rolünde. */
    public static final String CUSTOMER_ID = "customerId";

    /**
     * Yalnızca harici MCP istemcilerine OAuth ile verilen token'larda (RFC 9068): token'ın verildiği istemci. Web
     * girişindeki token'larda yoktur (ADR-011).
     */
    public static final String CLIENT_ID = "client_id";

    private JwtClaims() {
    }

    /** Doğrulanmış token'dan kullanıcı. Claim'ler tutarsızsa oturum geçersiz sayılır. */
    static CurrentUser toCurrentUser(Jwt jwt) {
        try {
            Role role = Role.valueOf(jwt.getClaimAsString(ROLE));
            Object customerId = jwt.getClaims().get(CUSTOMER_ID);
            return new CurrentUser(jwt.getSubject(), role,
                    customerId instanceof Number n ? n.longValue() : null);
        } catch (RuntimeException e) {
            throw new AccessDeniedException("Oturum bilgisi geçersiz. Lütfen yeniden giriş yapın.");
        }
    }
}
