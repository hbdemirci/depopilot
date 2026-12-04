package com.depopilot.server.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

/** Web girişi ve harici istemci token'larının {@code iss}/{@code aud} kuralı ({@code JwtConfig}, ADR-011). */
class TokenIssuerValidatorTest {

    private static final String AS = "https://depo.example.com";
    private static final String MCP = AS + "/mcp";
    private final OAuth2TokenValidator<Jwt> validator = JwtConfig.issuerAndAudience("depopilot", AS, MCP);

    @Test
    void loginTokensNeedNoAudience() {
        assertThat(valid(b -> b.issuer("depopilot"))).isTrue();
    }

    @Test
    void externalClientTokensMustBeForThisMcpResource() {
        assertThat(valid(b -> b.issuer(AS).audience(List.of(MCP)).claim("client_id", "c"))).isTrue();
        assertThat(valid(b -> b.issuer(AS).claim("client_id", "c"))).isFalse();
        assertThat(valid(b -> b.issuer(AS).audience(List.of("https://baska.example.com/mcp")).claim("client_id", "c")))
                .isFalse();
        assertThat(valid(b -> b.issuer(AS).audience(List.of(MCP)))).isFalse();
    }

    @Test
    void unknownIssuersAreRejected() {
        assertThat(valid(b -> b.issuer("baska-sistem").audience(List.of(MCP)).claim("client_id", "c"))).isFalse();
    }

    private boolean valid(Consumer<Jwt.Builder> claims) {
        Jwt.Builder builder = Jwt.withTokenValue("t").header("alg", "RS256").subject("mudur")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).claim("role", "MANAGER");
        claims.accept(builder);
        return !validator.validate(builder.build()).hasErrors();
    }
}
