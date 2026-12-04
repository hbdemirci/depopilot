package com.depopilot.server.security.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.server.authorization.OAuth2ClientRegistration;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

/** Dinamik istemci kaydı kuralları ve {@code redirect_uri} kontrolü (ADR-011). */
class McpClientRegistrationsTest {

    private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
    private final OAuthProperties properties = new OAuthProperties("https://depo.example.com", null, null);

    @ParameterizedTest
    @ValueSource(strings = {
            "https://claude.ai/api/mcp/auth_callback",
            "https://chatgpt.com/connector_platform_oauth_redirect",
            "http://localhost:33418/callback",
            "http://127.0.0.1:5000/cb",
            "http://[::1]:5000/cb",
            "cursor://anysphere.cursor-mcp/oauth/callback"})
    void acceptsHttpsLoopbackAndAppSchemes(String redirectUri) {
        McpClientRegistrations.validateRedirectUri(redirectUri);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://kotu.example.com/cb",
            "http://localhost.kotu.example.com/cb",
            "javascript:alert(1)",
            "data:text/html,x",
            "file:///etc/passwd",
            "/goreli/adres",
            "https://claude.ai/cb#parca",
            "https:///hostsuz"})
    void rejectsUnsafeRedirectUris(String redirectUri) {
        assertThatThrownBy(() -> McpClientRegistrations.validateRedirectUri(redirectUri))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        e -> assertThat(e.getError().getErrorCode()).isEqualTo("invalid_redirect_uri"));
    }

    @Test
    void registrationNeedsARedirectUriAndASupportedMethod() {
        assertThatThrownBy(() -> McpClientRegistrations.validate(OAuth2ClientRegistration.builder()
                .clientName("x").build()))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        e -> assertThat(e.getError().getErrorCode()).isEqualTo("invalid_redirect_uri"));
        assertThatThrownBy(() -> McpClientRegistrations.validate(registration("private_key_jwt").build()))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        e -> assertThat(e.getError().getErrorCode()).isEqualTo("invalid_client_metadata"));
        assertThatThrownBy(() -> McpClientRegistrations.validate(registration("none")
                .grantType("client_credentials").build()))
                .isInstanceOf(OAuth2AuthenticationException.class);
    }

    @Test
    void publicClientGetsFixedSettingsRegardlessOfTheRequest() {
        RegisteredClient client = convert(registration("none")
                .grantType("authorization_code").grantType("client_credentials").scope("admin").build());

        assertThat(client.getClientAuthenticationMethods()).containsExactly(ClientAuthenticationMethod.NONE);
        assertThat(client.getClientSecret()).isNull();
        assertThat(client.getAuthorizationGrantTypes()).containsExactlyInAnyOrder(
                AuthorizationGrantType.AUTHORIZATION_CODE, AuthorizationGrantType.REFRESH_TOKEN);
        assertThat(client.getScopes()).containsExactly(OAuthProperties.MCP_SCOPE);
        assertThat(client.getRedirectUris()).containsExactly("https://claude.ai/api/mcp/auth_callback");
        assertThat(client.getClientSettings().isRequireProofKey()).isTrue();
        assertThat(client.getClientSettings().isRequireAuthorizationConsent()).isTrue();
        assertThat(client.getTokenSettings().isReuseRefreshTokens()).isFalse();
        assertThat(client.getTokenSettings().getAccessTokenTimeToLive()).isEqualTo(properties.accessTokenTtl());
        assertThat(client.getTokenSettings().getRefreshTokenTimeToLive()).isEqualTo(properties.refreshTokenTtl());
        assertThat(client.getClientIdIssuedAt()).isEqualTo(NOW);
        assertThat(client.getClientId()).hasSizeGreaterThanOrEqualTo(40);
    }

    @Test
    void confidentialClientsGetASecret() {
        RegisteredClient post = convert(registration("client_secret_post").build());
        assertThat(post.getClientAuthenticationMethods()).containsExactly(ClientAuthenticationMethod.CLIENT_SECRET_POST);
        assertThat(post.getClientSecret()).hasSizeGreaterThanOrEqualTo(60);

        RegisteredClient unspecified = convert(registration(null).build());
        assertThat(unspecified.getClientAuthenticationMethods())
                .containsExactly(ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
        assertThat(unspecified.getClientSecret()).isNotBlank();
    }

    @Test
    void clientNameIsCleanedAndLimited() {
        assertThat(convert(OAuth2ClientRegistration.builder().redirectUri("https://claude.ai/api/mcp/auth_callback")
                .tokenEndpointAuthenticationMethod("none").build()).getClientName())
                .isEqualTo(McpClientRegistrations.DEFAULT_CLIENT_NAME);
        assertThat(convert(registration("none").clientName("   ").build()).getClientName())
                .isEqualTo(McpClientRegistrations.DEFAULT_CLIENT_NAME);
        assertThat(convert(registration("none").clientName("  Claude\nDesktop ").build()).getClientName())
                .isEqualTo("Claude Desktop");
        assertThat(convert(registration("none").clientName("x".repeat(500)).build()).getClientName())
                .hasSize(McpClientRegistrations.MAX_CLIENT_NAME_LENGTH);
    }

    @Test
    void loopbackHosts() {
        assertThat(RedirectUris.isLoopback("localhost")).isTrue();
        assertThat(RedirectUris.isLoopback("LOCALHOST")).isTrue();
        assertThat(RedirectUris.isLoopback("127.0.0.1")).isTrue();
        assertThat(RedirectUris.isLoopback("[::1]")).isTrue();
        assertThat(RedirectUris.isLoopback("localhost.example.com")).isFalse();
        assertThat(RedirectUris.isLoopback("10.0.0.1")).isFalse();
        assertThat(RedirectUris.isLoopback("127.kotu.example.com")).isFalse();
        assertThat(RedirectUris.isLoopback(null)).isFalse();
    }

    private RegisteredClient convert(OAuth2ClientRegistration registration) {
        return McpClientRegistrations.converter(properties, Clock.fixed(NOW, ZoneOffset.UTC)).convert(registration);
    }

    private static OAuth2ClientRegistration.Builder registration(String authMethod) {
        OAuth2ClientRegistration.Builder builder = OAuth2ClientRegistration.builder()
                .clientName("Claude")
                .redirectUri("https://claude.ai/api/mcp/auth_callback");
        if (authMethod != null) {
            builder.tokenEndpointAuthenticationMethod(authMethod);
        }
        return builder;
    }
}
