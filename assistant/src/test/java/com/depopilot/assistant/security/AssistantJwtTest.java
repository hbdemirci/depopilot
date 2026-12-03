package com.depopilot.assistant.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

/** Asistanın token kuralları sunucununkiyle aynı (ADR-006 #4); imza doğrulaması e2e testinde gerçek JWKS ile. */
class AssistantJwtTest {

    private final OAuth2TokenValidator<Jwt> validator = AssistantJwt.validator("depopilot");

    @Test
    void acceptsTokenIssuedByTheServer() {
        assertThat(validator.validate(token(b -> { })).hasErrors()).isFalse();
    }

    @Test
    void rejectsWrongIssuerMissingSubjectAndUnknownRole() {
        assertThat(validator.validate(token(b -> b.issuer("baska-sistem"))).hasErrors()).isTrue();
        assertThat(validator.validate(token(b -> b.subject(" "))).hasErrors()).isTrue();
        assertThat(validator.validate(token(b -> b.claim(ChatUser.ROLE_CLAIM, "ADMIN"))).hasErrors()).isTrue();
        assertThat(validator.validate(token(b -> b.claims(c -> c.remove(ChatUser.ROLE_CLAIM)))).hasErrors()).isTrue();
    }

    @Test
    void rejectsExpiredToken() {
        Instant past = Instant.now().minus(2, ChronoUnit.HOURS);
        assertThat(validator.validate(token(b -> b.issuedAt(past.minusSeconds(60)).expiresAt(past))).hasErrors())
                .isTrue();
    }

    @Test
    void chatUserCarriesTheTokenButNeverPrintsIt() {
        ChatUser user = ChatUser.from(token(b -> { }));

        assertThat(user.username()).isEqualTo("mudur");
        assertThat(user.role()).isEqualTo(UserRole.MANAGER);
        assertThat(user.token()).isEqualTo("gizli-token");
        assertThat(user.toString()).doesNotContain("gizli-token");
    }

    private static Jwt token(Consumer<Jwt.Builder> customizer) {
        Instant now = Instant.now();
        Jwt.Builder builder = Jwt.withTokenValue("gizli-token")
                .header("alg", "RS256")
                .issuer("depopilot")
                .subject("mudur")
                .claim(ChatUser.ROLE_CLAIM, "MANAGER")
                .issuedAt(now)
                .expiresAt(now.plus(1, ChronoUnit.HOURS));
        customizer.accept(builder);
        return builder.build();
    }
}
