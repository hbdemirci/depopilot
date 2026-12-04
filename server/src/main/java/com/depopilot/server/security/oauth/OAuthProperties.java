package com.depopilot.server.security.oauth;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Harici MCP istemcileri (Claude, ChatGPT ...) için OAuth 2.1 yetkilendirme sunucusu ayarları ({@code depopilot.oauth},
 * ADR-011).
 *
 * @param publicUrl       sunucunun dışarıdan görünen kök adresi ({@code DEPOPILOT_PUBLIC_URL}), ör.
 *                        {@code https://depopilot.example.com} ya da bir tünel adresi. Yetkilendirme sunucusunun
 *                        {@code issuer}'ı budur; MCP kaynağı {@code <publicUrl>/mcp}. İstekten türetilmez: tünel veya
 *                        ters vekil arkasında da token'lardaki adres sabit kalır.
 * @param accessTokenTtl  harici istemciye verilen erişim token'ının ömrü
 * @param refreshTokenTtl yenileme token'ının ömrü; her kullanımda yenisiyle değişir
 */
@ConfigurationProperties("depopilot.oauth")
public record OAuthProperties(String publicUrl, Duration accessTokenTtl, Duration refreshTokenTtl) {

    /** Harici istemcilere verilen tek kapsam: rolün izin verdiği MCP tool'ları. */
    public static final String MCP_SCOPE = "mcp";

    public static final String DEFAULT_PUBLIC_URL = "http://localhost:8080";
    static final String MCP_PATH = "/mcp";
    static final String RESOURCE_METADATA_PATH = "/.well-known/oauth-protected-resource";

    public OAuthProperties {
        if (publicUrl == null || publicUrl.isBlank()) {
            publicUrl = DEFAULT_PUBLIC_URL;
        }
        publicUrl = publicUrl.strip();
        while (publicUrl.endsWith("/")) {
            publicUrl = publicUrl.substring(0, publicUrl.length() - 1);
        }
        validate(publicUrl);
        if (accessTokenTtl == null) {
            accessTokenTtl = Duration.ofHours(1);
        }
        if (refreshTokenTtl == null) {
            refreshTokenTtl = Duration.ofDays(30);
        }
        if (!accessTokenTtl.isPositive() || !refreshTokenTtl.isPositive()) {
            throw new IllegalArgumentException("depopilot.oauth token ömürleri pozitif olmalı");
        }
    }

    /** Yetkilendirme sunucusunun {@code issuer}'ı; harici istemcilerin token'larındaki {@code iss}. */
    public String issuer() {
        return publicUrl;
    }

    /** MCP kaynağının kimliği (RFC 8707/9728): kullanıcının istemciye girdiği adres; token'lardaki {@code aud}. */
    public String mcpResource() {
        return publicUrl + MCP_PATH;
    }

    /** 401 yanıtlarındaki {@code WWW-Authenticate: Bearer resource_metadata="..."} adresi. */
    public String resourceMetadataUrl() {
        return publicUrl + RESOURCE_METADATA_PATH + MCP_PATH;
    }

    /** RFC 8707 {@code resource} değeri bu sunucunun MCP kaynağı mı (sondaki {@code /} yok sayılır). */
    public boolean isMcpResource(String resource) {
        if (resource == null) {
            return false;
        }
        String normalized = resource.strip();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized.equals(mcpResource()) || normalized.equals(publicUrl);
    }

    private static void validate(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("depopilot.oauth.public-url geçerli bir adres değil: " + url, e);
        }
        boolean http = "http".equals(uri.getScheme()) || "https".equals(uri.getScheme());
        boolean rootOnly = uri.getRawPath() == null || uri.getRawPath().isEmpty();
        if (!http || uri.getHost() == null || !rootOnly || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException(
                    "depopilot.oauth.public-url yalnızca şema ve adres içermeli (ör. https://depo.example.com): " + url);
        }
    }
}
