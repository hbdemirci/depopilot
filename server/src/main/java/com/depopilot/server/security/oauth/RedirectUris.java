package com.depopilot.server.security.oauth;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationValidator;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Yetkilendirme isteğindeki {@code redirect_uri} kontrolü. Spring yalnızca IP biçimindeki loopback adreslerde
 * (127.0.0.1, [::1]) portu yok sayar; Claude Code gibi istemciler {@code http://localhost:<port>/callback} kullanır
 * ve portu her oturumda değişebilir. OAuth 2.1 (bölüm 8.4.2) loopback adreslerde her porta izin verir; burada
 * {@code localhost} da loopback sayılır. Diğer adresler Spring'in tam eşleşme kuralıyla denetlenir.
 */
final class RedirectUris {

    private static final Pattern IPV4_LOOPBACK = Pattern.compile("127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}");

    private RedirectUris() {
    }

    static boolean isLoopback(String host) {
        if (host == null) {
            return false;
        }
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("localhost") || h.equals("[::1]") || h.equals("[0:0:0:0:0:0:0:1]")
                || IPV4_LOOPBACK.matcher(h).matches();
    }

    /** Spring'in varsayılan {@code redirect_uri} doğrulayıcısı; {@code localhost} için port yok sayılır. */
    static Consumer<OAuth2AuthorizationCodeRequestAuthenticationContext> validator() {
        return context -> {
            OAuth2AuthorizationCodeRequestAuthenticationToken request = context.getAuthentication();
            String requested = request.getRedirectUri();
            UriComponents uri = parse(requested);
            if (uri != null && "localhost".equalsIgnoreCase(uri.getHost())) {
                boolean registered = context.getRegisteredClient().getRedirectUris().stream()
                        .anyMatch(r -> sameIgnoringPort(r, uri));
                if (!registered) {
                    OAuth2Error error = new OAuth2Error(OAuth2ErrorCodes.INVALID_REQUEST,
                            "OAuth 2.0 Parameter: " + OAuth2ParameterNames.REDIRECT_URI, null);
                    throw new OAuth2AuthorizationCodeRequestAuthenticationException(error, null);
                }
                return;
            }
            OAuth2AuthorizationCodeRequestAuthenticationValidator.DEFAULT_REDIRECT_URI_VALIDATOR.accept(context);
        };
    }

    private static boolean sameIgnoringPort(String registered, UriComponents requested) {
        UriComponents candidate = parse(registered);
        if (candidate == null || requested.getFragment() != null) {
            return false;
        }
        return UriComponentsBuilder.fromUriString(registered).port(requested.getPort()).build().toUriString()
                .equals(requested.toUriString());
    }

    private static UriComponents parse(String uri) {
        if (uri == null) {
            return null;
        }
        try {
            return UriComponentsBuilder.fromUriString(uri).build();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
