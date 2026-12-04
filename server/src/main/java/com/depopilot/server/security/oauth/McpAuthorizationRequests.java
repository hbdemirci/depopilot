package com.depopilot.server.security.oauth;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.function.Consumer;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationValidator;
import org.springframework.security.web.authentication.AuthenticationConverter;

/** Yetkilendirme isteği ({@code /oauth2/authorize}) kuralları. */
final class McpAuthorizationRequests {

    /** RFC 8707 kaynak parametresi. */
    static final String RESOURCE = "resource";
    static final String INVALID_TARGET = "invalid_target";

    private McpAuthorizationRequests() {
    }

    /**
     * Spring'in doğrulayıcısının yerine: {@code redirect_uri} ({@link RedirectUris}), kapsam (istenen kapsamlar
     * kayıtlı olmalı; Spring varsayılanı) ve {@code resource} (verilmişse bu sunucunun MCP kaynağı olmalı).
     */
    static Consumer<OAuth2AuthorizationCodeRequestAuthenticationContext> validator(OAuthProperties properties) {
        return RedirectUris.validator()
                .andThen(OAuth2AuthorizationCodeRequestAuthenticationValidator.DEFAULT_SCOPE_VALIDATOR)
                .andThen(context -> validateResource(context, properties));
    }

    private static void validateResource(OAuth2AuthorizationCodeRequestAuthenticationContext context,
            OAuthProperties properties) {
        OAuth2AuthorizationCodeRequestAuthenticationToken request = context.getAuthentication();
        Object resource = request.getAdditionalParameters().get(RESOURCE);
        if (resource == null || (resource instanceof String value && properties.isMcpResource(value))) {
            return;
        }
        // redirect_uri bu noktada doğrulandı: hata istemciye yönlendirmeyle döner (RFC 8707 bölüm 2).
        String redirectUri = request.getRedirectUri() != null ? request.getRedirectUri()
                : context.getRegisteredClient().getRedirectUris().iterator().next();
        var result = new OAuth2AuthorizationCodeRequestAuthenticationToken(request.getAuthorizationUri(),
                request.getClientId(), (Authentication) request.getPrincipal(), redirectUri, request.getState(),
                request.getScopes(), request.getAdditionalParameters());
        result.setAuthenticated(true);
        throw new OAuth2AuthorizationCodeRequestAuthenticationException(
                new OAuth2Error(INVALID_TARGET, "OAuth 2.0 Parameter: resource", null), result);
    }

    /**
     * Kapsam belirtmeyen istekte {@value OAuthProperties#MCP_SCOPE} kapsamını varsayar. Spring izin ekranında hiçbir
     * kapsam onaylanmazsa isteği reddeder; kapsam göndermeyen istemciler (MCP'de isteğe bağlıdır) aksi halde hiç
     * bağlanamazdı.
     */
    static AuthenticationConverter withDefaultScope(AuthenticationConverter delegate) {
        return (HttpServletRequest httpRequest) -> {
            Authentication converted = delegate.convert(httpRequest);
            if (converted instanceof OAuth2AuthorizationCodeRequestAuthenticationToken request
                    && request.getScopes().isEmpty()) {
                return new OAuth2AuthorizationCodeRequestAuthenticationToken(request.getAuthorizationUri(),
                        request.getClientId(), (Authentication) request.getPrincipal(), request.getRedirectUri(),
                        request.getState(), Set.of(OAuthProperties.MCP_SCOPE), request.getAdditionalParameters());
            }
            return converted;
        };
    }
}
