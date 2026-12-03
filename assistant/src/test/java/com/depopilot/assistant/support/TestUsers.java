package com.depopilot.assistant.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import com.depopilot.assistant.security.ChatUser;
import com.depopilot.assistant.security.UserRole;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Test kullanıcıları ve MockMvc için doğrulanmış JWT. */
public final class TestUsers {

    private TestUsers() {
    }

    public static ChatUser user(String username, UserRole role, String token) {
        return new ChatUser(username, role, token, Instant.now().plus(1, ChronoUnit.HOURS));
    }

    public static ChatUser user(String username, UserRole role, String token, Instant expiresAt) {
        return new ChatUser(username, role, token, expiresAt);
    }

    /** İmza doğrulamasını atlayan, sunucunun ürettiğiyle aynı claim'leri taşıyan token. */
    public static RequestPostProcessor bearer(String username, UserRole role, String token) {
        Instant now = Instant.now();
        return jwt().jwt(j -> j
                .tokenValue(token)
                .issuer("depopilot")
                .subject(username)
                .claim(ChatUser.ROLE_CLAIM, role.name())
                .issuedAt(now)
                .expiresAt(now.plus(1, ChronoUnit.HOURS)));
    }
}
