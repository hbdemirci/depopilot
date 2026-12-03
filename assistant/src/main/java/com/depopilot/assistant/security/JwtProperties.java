package com.depopilot.assistant.security;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Token doğrulama ayarları. Açık anahtar sunucunun JWKS uç noktasından alınır (ADR-006 #1); anahtar ilk istekte
 * çekilir, bu yüzden asistan sunucudan önce açılabilir.
 *
 * @param jwkSetUri sunucunun {@code /.well-known/jwks.json} adresi
 * @param issuer token'ın {@code iss} claim'inde beklenen değer (sunucunun {@code depopilot.security.jwt.issuer}'ı)
 */
@Validated
@ConfigurationProperties("depopilot.assistant.security.jwt")
public record JwtProperties(@NotBlank String jwkSetUri, @NotBlank String issuer) {
}
