package com.depopilot.server.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class AuthViews {

    private AuthViews() {
    }

    public record LoginRequest(
            @NotBlank(message = "Kullanıcı adı boş olamaz.") @Size(max = 64, message = "Kullanıcı adı çok uzun.")
            String username,
            @NotBlank(message = "Şifre boş olamaz.") @Size(max = 128, message = "Şifre çok uzun.")
            String password) {

        @Override
        public String toString() {
            return "LoginRequest[username=" + username + ", password=***]";
        }
    }

    /** OAuth2 token yanıtına benzer; {@code expiresIn} saniye. */
    public record LoginResponse(String accessToken, String tokenType, long expiresIn, Instant expiresAt,
            UserInfo user) {

        @Override
        public String toString() {
            return "LoginResponse[user=" + user.username() + ", expiresAt=" + expiresAt + "]";
        }
    }

    public record UserInfo(String username, String fullName, Role role, String roleLabel, Long customerId) {

        static UserInfo from(AppUser user) {
            return new UserInfo(user.getUsername(), user.getFullName(), user.getRole(), user.getRole().label(),
                    user.getCustomerId());
        }
    }
}
