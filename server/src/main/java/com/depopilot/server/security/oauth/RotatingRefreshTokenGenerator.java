package com.depopilot.server.security.oauth;

import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import org.springframework.security.crypto.keygen.Base64StringKeyGenerator;
import org.springframework.security.crypto.keygen.StringKeyGenerator;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.OAuth2RefreshTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;

/**
 * Yenileme token'ı üretir; Spring'in {@link OAuth2RefreshTokenGenerator}'ından tek farkı, gizli anahtarı olmayan
 * (public, PKCE kullanan) istemcilere de üretmesidir. Claude, Claude Code ve ChatGPT bu tür istemcilerdir ve
 * yenileme token'ı olmadan bağlantı erişim token'ı dolunca kopar.
 *
 * <p>OAuth 2.1 (bölüm 4.3.1) public istemcilere yenileme token'ını, token gönderene bağlı ya da tek kullanımlık
 * olması şartıyla verir: istemcilerin {@code reuseRefreshTokens} ayarı kapalıdır ({@link McpClientRegistrations}),
 * her yenilemede yeni token verilir ve eskisi geçersiz olur (ADR-011).
 */
final class RotatingRefreshTokenGenerator implements OAuth2TokenGenerator<OAuth2RefreshToken> {

    private final StringKeyGenerator keyGenerator =
            new Base64StringKeyGenerator(Base64.getUrlEncoder().withoutPadding(), 96);
    private final Clock clock;

    RotatingRefreshTokenGenerator(Clock clock) {
        this.clock = clock;
    }

    @Override
    public OAuth2RefreshToken generate(OAuth2TokenContext context) {
        if (!OAuth2TokenType.REFRESH_TOKEN.equals(context.getTokenType())
                || !context.getRegisteredClient().getAuthorizationGrantTypes()
                        .contains(AuthorizationGrantType.REFRESH_TOKEN)) {
            return null;
        }
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(context.getRegisteredClient().getTokenSettings().getRefreshTokenTimeToLive());
        return new OAuth2RefreshToken(keyGenerator.generateKey(), issuedAt, expiresAt);
    }
}
