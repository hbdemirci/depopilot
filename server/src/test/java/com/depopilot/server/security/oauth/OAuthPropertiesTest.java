package com.depopilot.server.security.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OAuthPropertiesTest {

    @Test
    void derivesIssuerResourceAndMetadataFromThePublicUrl() {
        OAuthProperties properties = new OAuthProperties(" https://abc.ngrok-free.app/ ", null, null);
        assertThat(properties.issuer()).isEqualTo("https://abc.ngrok-free.app");
        assertThat(properties.mcpResource()).isEqualTo("https://abc.ngrok-free.app/mcp");
        assertThat(properties.resourceMetadataUrl())
                .isEqualTo("https://abc.ngrok-free.app/.well-known/oauth-protected-resource/mcp");
        assertThat(properties.accessTokenTtl()).isEqualTo(Duration.ofHours(1));
        assertThat(properties.refreshTokenTtl()).isEqualTo(Duration.ofDays(30));
    }

    @Test
    void defaultsToLocalhost() {
        assertThat(new OAuthProperties(null, null, null).issuer()).isEqualTo("http://localhost:8080");
    }

    @Test
    void recognizesItsOwnResource() {
        OAuthProperties properties = new OAuthProperties("https://depo.example.com", null, null);
        assertThat(properties.isMcpResource("https://depo.example.com/mcp")).isTrue();
        assertThat(properties.isMcpResource("https://depo.example.com/mcp/")).isTrue();
        assertThat(properties.isMcpResource("https://depo.example.com")).isTrue();
        assertThat(properties.isMcpResource("https://baska.example.com/mcp")).isFalse();
        assertThat(properties.isMcpResource("https://depo.example.com/mcp/baska")).isFalse();
        assertThat(properties.isMcpResource(null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"depo.example.com", "ftp://depo.example.com", "https://depo.example.com/alt",
            "https://depo.example.com?x=1", "https://depo.example.com#x"})
    void rejectsUrlsThatAreNotAPlainOrigin(String url) {
        assertThatThrownBy(() -> new OAuthProperties(url, null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tokenLifetimesMustBePositive() {
        assertThatThrownBy(() -> new OAuthProperties(null, Duration.ZERO, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
