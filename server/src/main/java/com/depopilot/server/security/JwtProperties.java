package com.depopilot.server.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT ayarları ({@code depopilot.security.jwt}).
 *
 * @param issuer     {@code iss} claim'i; doğrulamada da beklenir
 * @param ttl        token ömrü (varsayılan 8 saat, bir vardiya)
 * @param privateKey RSA özel anahtarı, PKCS#8 (PEM ya da tek satır base64). Yalnızca {@code .env} içinde
 *                   ({@code JWT_PRIVATE_KEY}) tutulur. Boşsa açılışta geçici bir anahtar üretilir.
 */
@ConfigurationProperties("depopilot.security.jwt")
public record JwtProperties(String issuer, Duration ttl, String privateKey) {

    public static final String DEFAULT_ISSUER = "depopilot";
    public static final Duration DEFAULT_TTL = Duration.ofHours(8);

    public JwtProperties {
        if (issuer == null || issuer.isBlank()) {
            issuer = DEFAULT_ISSUER;
        }
        if (ttl == null) {
            ttl = DEFAULT_TTL;
        }
        if (ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException("depopilot.security.jwt.ttl pozitif olmalı");
        }
    }

    public boolean hasPrivateKey() {
        return privateKey != null && !privateKey.isBlank();
    }

    @Override
    public String toString() {
        // Özel anahtar loglara veya hata mesajlarına düşmesin.
        return "JwtProperties[issuer=" + issuer + ", ttl=" + ttl + ", privateKey=" + (hasPrivateKey() ? "***" : "-")
                + "]";
    }
}
