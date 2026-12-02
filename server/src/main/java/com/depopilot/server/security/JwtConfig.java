package com.depopilot.server.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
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

    @Bean
    JwtEncoder jwtEncoder(RSAKey jwtSigningKey) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwtSigningKey)));
    }

    @Bean
    JwtDecoder jwtDecoder(RSAKey jwtSigningKey, JwtProperties properties) throws JOSEException {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(jwtSigningKey.toRSAPublicKey())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuer()),
                new JwtClaimValidator<String>(JwtClaimNames.SUB, sub -> sub != null && !sub.isBlank()),
                new JwtClaimValidator<Instant>(JwtClaimNames.EXP, Objects::nonNull),
                new JwtClaimValidator<Object>(JwtClaims.ROLE, JwtConfig::isKnownRole)));
        return decoder;
    }

    @Bean
    JwtTokenService jwtTokenService(JwtEncoder jwtEncoder, JwtProperties properties) {
        return new JwtTokenService(jwtEncoder, properties, Clock.systemUTC());
    }

    private static boolean isKnownRole(Object value) {
        return value instanceof String s && Arrays.stream(Role.values()).anyMatch(r -> r.name().equals(s));
    }
}
