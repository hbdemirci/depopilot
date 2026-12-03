package com.depopilot.assistant.security;

import java.time.Instant;
import java.util.Objects;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Sohbet isteğini yapan, token'ı doğrulanmış kullanıcı. {@code token} MCP çağrılarında sunucuya aynen iletilir
 * (spec 9.3); asistanın kendine ait yetkili hesabı yoktur.
 *
 * <p>{@code toString} token'ı yazmaz (loglara token yazılmaz).
 */
public record ChatUser(String username, UserRole role, String token, Instant expiresAt) {

    public static final String ROLE_CLAIM = "role";

    public ChatUser {
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(token, "token");
        Objects.requireNonNull(expiresAt, "expiresAt");
    }

    /** Doğrulanmış token'dan; doğrulayıcı {@code sub}, {@code exp} ve {@code role} claim'lerini zaten garanti eder. */
    public static ChatUser from(Jwt jwt) {
        return new ChatUser(jwt.getSubject(), UserRole.valueOf(jwt.getClaimAsString(ROLE_CLAIM)), jwt.getTokenValue(),
                Objects.requireNonNull(jwt.getExpiresAt(), "exp"));
    }

    @Override
    public String toString() {
        return "ChatUser[username=" + username + ", role=" + role + ", expiresAt=" + expiresAt + "]";
    }
}
