package com.depopilot.server.security;

import com.depopilot.server.security.oauth.OAuthProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Filtre zincirindeki 401/403 yanıtlarını, uygulamanın geri kalanı gibi Türkçe ProblemDetail gövdesiyle döner.
 * 401'de {@code WWW-Authenticate: Bearer ..., resource_metadata="..."} başlığı korunur: MCP istemcileri yetkilendirme
 * sunucusunu buradan bulur (RFC 9728). Adres istekten değil ayardan gelir; tünel veya ters vekil arkasında da doğrudur.
 */
@Component
class ProblemSecurityHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    static final String LOGIN_REQUIRED = "Bu işlem için oturum açmanız gerekiyor.";
    static final String INVALID_TOKEN = "Oturumunuz geçersiz veya süresi dolmuş. Lütfen yeniden giriş yapın.";
    static final String FORBIDDEN = "Bu işlem için yetkiniz yok.";

    private final BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
    private final JsonMapper json;

    ProblemSecurityHandlers(JsonMapper json, OAuthProperties oauth) {
        this.json = json;
        String resourceMetadata = oauth.resourceMetadataUrl();
        bearer.setResourceMetadataParameterResolver(request -> resourceMetadata);
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        bearer.commence(request, response, authException); // durum 401 + WWW-Authenticate
        String detail = authException instanceof OAuth2AuthenticationException ? INVALID_TOKEN : LOGIN_REQUIRED;
        write(request, response, HttpStatus.UNAUTHORIZED, "Kimlik doğrulama gerekli", detail);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            org.springframework.security.access.AccessDeniedException accessDeniedException) throws IOException {
        write(request, response, HttpStatus.FORBIDDEN, "Yetkisiz işlem", FORBIDDEN);
    }

    private void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String title,
            String detail) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "about:blank");
        body.put("title", title);
        body.put("status", status.value());
        body.put("detail", detail);
        body.put("instance", request.getRequestURI());
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        json.writeValue(response.getOutputStream(), body);
    }
}
