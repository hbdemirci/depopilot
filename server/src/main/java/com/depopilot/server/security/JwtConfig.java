package com.depopilot.server.security;

import com.depopilot.server.security.oauth.OAuthProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * İmza anahtarı, token üretici ve doğrulayıcı. Sunucu hem token üretir hem doğrular; doğrulama yerel açık anahtarla
 * yapılır (kendi JWKS uç noktasına HTTP çağrısı yok). Diğer servisler açık anahtarı JWKS'ten alır.
 *
 * <p>İki tür token kabul edilir, ikisi de aynı anahtarla imzalıdır (ADR-011):
 * <ul>
 * <li>web girişi ({@code POST /api/auth/login}): {@code iss} = {@code depopilot.security.jwt.issuer}; web arayüzü
 * ve sitedeki asistan kullanır.</li>
 * <li>harici MCP istemcisi (OAuth 2.1): {@code iss} = yetkilendirme sunucusunun adresi; {@code aud} bu sunucunun
 * MCP kaynağını içermek zorundadır (RFC 8707, MCP yetkilendirme belirtimi). Bu token'lar REST'te yetki taşımaz
 * ({@code SecurityConfig}).</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(JwtProperties.class)
class JwtConfig {

    private static final Logger log = LoggerFactory.getLogger(JwtConfig.class);

    @Bean
    RSAKey jwtSigningKey(JwtProperties properties) {
        if (properties.hasPrivateKey()) {
            return JwtKeys.parse(properties.privateKey());
        }
        log.warn("JWT_PRIVATE_KEY tanımlı değil; geçici bir imza anahtarı üretildi. Sunucu yeniden başlayınca "
                + "mevcut token'lar geçersiz olur.");
        return JwtKeys.generate();
    }

    /** Yalnızca açık anahtar; {@code /.well-known/jwks.json} bunu yayınlar. */
    @Bean
    JWKSet publicJwkSet(RSAKey jwtSigningKey) {
        return new JWKSet(jwtSigningKey.toPublicJWK());
    }

    /** Özel anahtarı da içerir; yetkilendirme sunucusu {@code /oauth2/jwks}'te yalnızca açık kısmını yayınlar. */
    @Bean
    JWKSource<SecurityContext> jwkSource(RSAKey jwtSigningKey) {
        return new ImmutableJWKSet<>(new JWKSet(jwtSigningKey));
    }

    @Bean
    JwtEncoder jwtEncoder(JWKSource<SecurityContext> jwkSource) {
        return new NimbusJwtEncoder(jwkSource);
    }

    @Bean
    JwtDecoder jwtDecoder(RSAKey jwtSigningKey, JwtProperties properties, OAuthProperties oauth)
            throws JOSEException {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(jwtSigningKey.toRSAPublicKey())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefault(),
                issuerAndAudience(properties.issuer(), oauth.issuer(), oauth.mcpResource()),
                new JwtClaimValidator<String>(JwtClaimNames.SUB, sub -> sub != null && !sub.isBlank()),
                new JwtClaimValidator<Instant>(JwtClaimNames.EXP, Objects::nonNull),
                new JwtClaimValidator<Object>(JwtClaims.ROLE, JwtConfig::isKnownRole)));
        return decoder;
    }

    /**
     * Web girişi token'ı ya da bu sunucunun MCP kaynağı için verilmiş harici istemci token'ı; başka {@code iss}
     * reddedilir. Hata açıklamaları {@code WWW-Authenticate} başlığına girdiği için ASCII'dir.
     */
    static OAuth2TokenValidator<Jwt> issuerAndAudience(String loginIssuer, String oauthIssuer, String mcpResource) {
        return token -> {
            String issuer = token.getClaimAsString(JwtClaimNames.ISS);
            if (loginIssuer.equals(issuer)) {
                return OAuth2TokenValidatorResult.success();
            }
            if (oauthIssuer.equals(issuer)) {
                List<String> audience = token.getAudience();
                boolean forThisServer = audience != null && audience.contains(mcpResource);
                return forThisServer && token.hasClaim(JwtClaims.CLIENT_ID) ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
                                "The token was not issued for this resource (aud)", null));
            }
            return OAuth2TokenValidatorResult.failure(new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
                    "The iss claim is not valid", null));
        };
    }

    @Bean
    JwtTokenService jwtTokenService(JwtEncoder jwtEncoder, JwtProperties properties) {
        return new JwtTokenService(jwtEncoder, properties, Clock.systemUTC());
    }

    private static boolean isKnownRole(Object value) {
        return value instanceof String s && Arrays.stream(Role.values()).anyMatch(r -> r.name().equals(s));
    }
}
