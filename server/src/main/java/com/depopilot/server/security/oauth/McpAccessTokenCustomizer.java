package com.depopilot.server.security.oauth;

import com.depopilot.server.security.AppUser;
import com.depopilot.server.security.AppUserRepository;
import com.depopilot.server.security.JwtClaims;
import java.util.Collections;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;

/**
 * Harici istemciye verilen erişim token'ını sunucunun beklediği biçime getirir:
 * <ul>
 * <li>{@code aud} = MCP kaynağı ({@code <publicUrl>/mcp}, RFC 8707). Spring varsayılanı istemci kimliğidir;
 * sunucu yalnızca kendisi için verilmiş token'ı kabul eder.</li>
 * <li>{@code role} ve müşteride {@code customerId}: web girişindeki token'la aynı claim'ler, böylece tool'lardaki
 * {@code AccessGuard} kontrolü değişmeden çalışır.</li>
 * <li>{@code client_id} (RFC 9068): token'ın hangi istemciye verildiği.</li>
 * </ul>
 * Kullanıcı her token üretiminde (yenilemede de) veritabanından okunur: rolü değişen kullanıcının yeni token'ı yeni
 * rolü taşır; pasif kullanıcı yenileme yapamaz.
 */
final class McpAccessTokenCustomizer implements OAuth2TokenCustomizer<JwtEncodingContext> {

    private final AppUserRepository users;
    private final OAuthProperties properties;

    McpAccessTokenCustomizer(AppUserRepository users, OAuthProperties properties) {
        this.users = users;
        this.properties = properties;
    }

    @Override
    public void customize(JwtEncodingContext context) {
        if (!OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
            return;
        }
        AppUser user = users.findByUsername(context.getPrincipal().getName())
                .filter(AppUser::isActive)
                .orElseThrow(() -> new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.INVALID_GRANT,
                        "user not found or inactive", null)));
        context.getJwsHeader().type("JWT");
        // Claim'ler yetkilendirme kaydıyla veritabanına yazılır ve yenilemede geri okunur; Spring Security yalnızca
        // tanıdığı koleksiyon sınıflarını okur (List.of(...) reddedilir).
        context.getClaims()
                .audience(Collections.singletonList(properties.mcpResource()))
                .claim(JwtClaims.ROLE, user.getRole().name())
                .claim(JwtClaims.CLIENT_ID, context.getRegisteredClient().getClientId());
        if (user.getCustomerId() != null) {
            context.getClaims().claim(JwtClaims.CUSTOMER_ID, user.getCustomerId());
        }
    }
}
