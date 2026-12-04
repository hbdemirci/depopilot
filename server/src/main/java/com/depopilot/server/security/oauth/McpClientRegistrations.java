package com.depopilot.server.security.oauth;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.crypto.keygen.Base64StringKeyGenerator;
import org.springframework.security.crypto.keygen.StringKeyGenerator;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.OAuth2ClientRegistration;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientRegistrationAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientRegistrationAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;

/**
 * Dinamik istemci kaydı (RFC 7591) kuralları. Hata açıklamaları protokol gereği ASCII ve İngilizcedir (RFC 6749
 * {@code error_description}); kullanıcıya değil istemci uygulamaya gider.
 *
 * <p>Kayıt açıktır (Claude ve ChatGPT önceden kayıt yapmadan bağlanır); kaydın kendisi hiçbir yetki vermez, yetki
 * kullanıcının girişi ve izin ekranıyla gelir.
 *
 * <p>Her istemci aynı biçimde kaydedilir; istekteki diğer değerler yok sayılır ve yanıtta gerçek değerler döner
 * (RFC 7591 bölüm 3.2.1): yalnızca {@code authorization_code} + {@code refresh_token}, PKCE zorunlu, izin ekranı
 * zorunlu, tek kapsam {@value OAuthProperties#MCP_SCOPE}, imzalı JWT erişim token'ı, tek kullanımlık yenileme
 * token'ı.
 */
final class McpClientRegistrations {

    static final int MAX_CLIENT_NAME_LENGTH = 200;
    static final String DEFAULT_CLIENT_NAME = "MCP istemcisi";
    private static final String INVALID_CLIENT_METADATA = "invalid_client_metadata";
    private static final String ERROR_URI = "https://datatracker.ietf.org/doc/html/rfc7591#section-3.2.2";
    private static final Set<String> SUPPORTED_AUTH_METHODS = Set.of(ClientAuthenticationMethod.NONE.getValue(),
            ClientAuthenticationMethod.CLIENT_SECRET_BASIC.getValue(),
            ClientAuthenticationMethod.CLIENT_SECRET_POST.getValue());
    /** Uygulama adına çalışan, tarayıcıyı başka bir şeye yönlendirebilecek şemalar. */
    private static final Set<String> UNSAFE_SCHEMES = Set.of("javascript", "data", "vbscript", "file", "blob");

    private McpClientRegistrations() {
    }

    /** Kayıt isteğini doğrular; hata RFC 7591 hata kodlarıyla 400 olarak döner. */
    static Consumer<OAuth2ClientRegistrationAuthenticationContext> validator() {
        return context -> validate(
                context.<OAuth2ClientRegistrationAuthenticationToken>getAuthentication().getClientRegistration());
    }

    static void validate(OAuth2ClientRegistration registration) {
        List<String> redirectUris = registration.getRedirectUris();
        if (redirectUris == null || redirectUris.isEmpty()) {
            throw error(OAuth2ErrorCodes.INVALID_REDIRECT_URI, "redirect_uris is required");
        }
        redirectUris.forEach(McpClientRegistrations::validateRedirectUri);
        String method = registration.getTokenEndpointAuthenticationMethod();
        if (method != null && !SUPPORTED_AUTH_METHODS.contains(method)) {
            throw error(INVALID_CLIENT_METADATA, "unsupported token_endpoint_auth_method: " + method);
        }
        List<String> grantTypes = registration.getGrantTypes();
        if (grantTypes != null && !grantTypes.isEmpty()
                && !grantTypes.contains(AuthorizationGrantType.AUTHORIZATION_CODE.getValue())) {
            throw error(INVALID_CLIENT_METADATA, "grant_types must include authorization_code");
        }
    }

    /**
     * {@code https}; {@code http} yalnızca bu makineye (localhost, 127.0.0.1, [::1]; Claude Code gibi masaüstü
     * istemciler); masaüstü uygulamalarının kendi şemaları (RFC 8252 7.1) tehlikeli şemalar hariç.
     */
    static void validateRedirectUri(String redirectUri) {
        URI uri;
        try {
            uri = new URI(redirectUri);
        } catch (URISyntaxException e) {
            throw error(OAuth2ErrorCodes.INVALID_REDIRECT_URI, "invalid redirect_uri");
        }
        String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
        if (scheme == null || uri.getRawFragment() != null || UNSAFE_SCHEMES.contains(scheme)) {
            throw error(OAuth2ErrorCodes.INVALID_REDIRECT_URI, "invalid redirect_uri");
        }
        if (("https".equals(scheme) || "http".equals(scheme)) && uri.getHost() == null) {
            throw error(OAuth2ErrorCodes.INVALID_REDIRECT_URI, "invalid redirect_uri");
        }
        if ("http".equals(scheme) && !RedirectUris.isLoopback(uri.getHost())) {
            throw error(OAuth2ErrorCodes.INVALID_REDIRECT_URI,
                    "redirect_uri must use https (http is allowed only for localhost)");
        }
    }

    /** Kayıt isteğini, istekten bağımsız sabit ayarlarla kayıtlı istemciye dönüştürür. */
    static Converter<OAuth2ClientRegistration, RegisteredClient> converter(OAuthProperties properties,
            Clock clock) {
        StringKeyGenerator clientIds = new Base64StringKeyGenerator(Base64.getUrlEncoder().withoutPadding(), 32);
        StringKeyGenerator secrets = new Base64StringKeyGenerator(Base64.getUrlEncoder().withoutPadding(), 48);
        return registration -> {
            RegisteredClient.Builder client = RegisteredClient.withId(UUID.randomUUID().toString())
                    .clientId(clientIds.generateKey())
                    .clientIdIssuedAt(clock.instant())
                    .clientName(clientName(registration.getClientName()))
                    .redirectUris(uris -> uris.addAll(registration.getRedirectUris()))
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                    .scope(OAuthProperties.MCP_SCOPE)
                    .clientSettings(ClientSettings.builder()
                            .requireProofKey(true)
                            .requireAuthorizationConsent(true)
                            .build())
                    .tokenSettings(TokenSettings.builder()
                            .accessTokenFormat(OAuth2TokenFormat.SELF_CONTAINED)
                            .accessTokenTimeToLive(properties.accessTokenTtl())
                            .refreshTokenTimeToLive(properties.refreshTokenTtl())
                            .reuseRefreshTokens(false)
                            .build());
            String method = registration.getTokenEndpointAuthenticationMethod();
            if (ClientAuthenticationMethod.NONE.getValue().equals(method)) {
                client.clientAuthenticationMethod(ClientAuthenticationMethod.NONE);
            } else if (ClientAuthenticationMethod.CLIENT_SECRET_POST.getValue().equals(method)) {
                client.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                        .clientSecret(secrets.generateKey());
            } else {
                // RFC 7591: belirtilmezse client_secret_basic. Gizli anahtar kaydedilmeden önce BCrypt'lenir.
                client.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                        .clientSecret(secrets.generateKey());
            }
            return client.build();
        };
    }

    private static String clientName(String requested) {
        if (requested == null || requested.isBlank()) {
            return DEFAULT_CLIENT_NAME;
        }
        String name = requested.strip().replaceAll("\\p{Cntrl}", " ");
        return name.length() > MAX_CLIENT_NAME_LENGTH ? name.substring(0, MAX_CLIENT_NAME_LENGTH) : name;
    }

    private static OAuth2AuthenticationException error(String code, String description) {
        return new OAuth2AuthenticationException(new OAuth2Error(code, description, ERROR_URI));
    }
}
