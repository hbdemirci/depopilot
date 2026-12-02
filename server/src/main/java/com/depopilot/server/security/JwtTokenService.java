package com.depopilot.server.security;

import java.time.Clock;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

/**
 * Erişim token'ı üretir (RS256). Claim'ler: {@code iss}, {@code sub} (kullanıcı adı), {@code iat}, {@code exp},
 * {@code role} ve yalnızca müşteride {@code customerId}. Token kişisel veri (ad, adres) taşımaz.
 *
 * <p>Süreler gerçek saatle hesaplanır, simülasyon saatiyle değil: token ömrü güvenlik içindir ve token'ı
 * doğrulayan diğer servisler (assistant) gerçek saati kullanır (ADR-006).
 */
public class JwtTokenService {

    private final JwtEncoder encoder;
    private final JwtProperties properties;
    private final Clock clock;

    public JwtTokenService(JwtEncoder encoder, JwtProperties properties, Clock clock) {
        this.encoder = encoder;
        this.properties = properties;
        this.clock = clock;
    }

    public IssuedToken issue(CurrentUser user) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.ttl());
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(user.username())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(JwtClaims.ROLE, user.role().name());
        if (user.customerId() != null) {
            claims.claim(JwtClaims.CUSTOMER_ID, user.customerId());
        }
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).type("JWT").build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new IssuedToken(token, expiresAt, properties.ttl().toSeconds());
    }

    /** @param expiresInSeconds token ömrü, OAuth2 {@code expires_in} gibi */
    public record IssuedToken(String value, Instant expiresAt, long expiresInSeconds) {

        @Override
        public String toString() {
            return "IssuedToken[expiresAt=" + expiresAt + "]";
        }
    }
}
