package com.depopilot.server.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.simulator.seed.SeedGenerator;
import com.jayway.jsonpath.JsonPath;
import io.modelcontextprotocol.client.McpSyncClient;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Harici MCP istemcisinin (Claude, ChatGPT, Claude Code) OAuth 2.1 ile bağlanması, gerçek HTTP üzerinden ve bir
 * tarayıcı gibi (çerezler, yönlendirmeler, CSRF'li giriş formu): keşif (RFC 9728 + RFC 8414), dinamik kayıt
 * (RFC 7591), PKCE'li yetkilendirme, giriş ve izin sayfası, token, MCP tool çağrısı, yenileme token'ı rotasyonu.
 * Yetkilendirme sunucusunun dış adresi {@value McpTestSupport#PUBLIC_URL}; istekler {@code localhost:<port>}'a gider
 * (tünel arkasındaki gibi).
 */
class McpOAuthFlowTest extends McpTestSupport {

    private static final String CLAUDE_CALLBACK = "https://claude.ai/api/mcp/auth_callback";
    private static final String MCP_RESOURCE = PUBLIC_URL + "/mcp";
    private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");

    @Autowired
    private JwtDecoder decoder;

    @Autowired
    private JwtEncoder encoder;

    @Test
    void discoveryLeadsTheClientToTheAuthorizationServer() {
        Browser browser = new Browser();
        HttpResponse<String> unauthorized = browser.post("/mcp", "application/json", "{}", null);
        assertThat(unauthorized.statusCode()).isEqualTo(401);
        assertThat(unauthorized.headers().firstValue("WWW-Authenticate")).hasValueSatisfying(header -> assertThat(
                header).startsWith("Bearer").contains(
                        "resource_metadata=\"" + PUBLIC_URL + "/.well-known/oauth-protected-resource/mcp\""));

        String resource = browser.get("/.well-known/oauth-protected-resource/mcp").body();
        assertThat(read(resource, "$.resource")).isEqualTo(MCP_RESOURCE);
        assertThat(JsonPath.<List<String>>read(resource, "$.authorization_servers")).containsExactly(PUBLIC_URL);
        assertThat(JsonPath.<List<String>>read(resource, "$.scopes_supported")).containsExactly("mcp");

        String metadata = browser.get("/.well-known/oauth-authorization-server").body();
        assertThat(read(metadata, "$.issuer")).isEqualTo(PUBLIC_URL);
        assertThat(read(metadata, "$.authorization_endpoint")).isEqualTo(PUBLIC_URL + "/oauth2/authorize");
        assertThat(read(metadata, "$.token_endpoint")).isEqualTo(PUBLIC_URL + "/oauth2/token");
        assertThat(read(metadata, "$.registration_endpoint")).isEqualTo(PUBLIC_URL + "/oauth2/register");
        assertThat(JsonPath.<List<String>>read(metadata, "$.code_challenge_methods_supported"))
                .containsExactly("S256");
        assertThat(JsonPath.<List<String>>read(metadata, "$.grant_types_supported"))
                .containsExactly("authorization_code", "refresh_token");
        assertThat(JsonPath.<List<String>>read(metadata, "$.token_endpoint_auth_methods_supported"))
                .contains("none");
    }

    @Test
    void managerConnectsAndCallsToolsWithTheirOwnRole() {
        Browser browser = new Browser();
        String clientId = browser.register(CLAUDE_CALLBACK, "none");
        Pkce pkce = new Pkce();

        Map<String, String> callback = browser.authorize(clientId, CLAUDE_CALLBACK, pkce, "mudur", true);
        assertThat(callback).containsEntry("state", "istemci-durumu").containsKey("code");

        String tokens = browser.token(Map.of("grant_type", "authorization_code", "code", callback.get("code"),
                "redirect_uri", CLAUDE_CALLBACK, "client_id", clientId, "code_verifier", pkce.verifier));
        assertThat(read(tokens, "$.token_type")).isEqualTo("Bearer");
        assertThat(read(tokens, "$.scope")).isEqualTo("mcp");
        assertThat(JsonPath.<Integer>read(tokens, "$.expires_in")).isBetween(3500, 3600);
        String accessToken = read(tokens, "$.access_token");
        String refreshToken = read(tokens, "$.refresh_token");

        Jwt jwt = decoder.decode(accessToken);
        assertThat(jwt.getClaimAsString("iss")).isEqualTo(PUBLIC_URL);
        assertThat(jwt.getAudience()).containsExactly(MCP_RESOURCE);
        assertThat(jwt.getSubject()).isEqualTo("mudur");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("MANAGER");
        assertThat(jwt.getClaimAsString("client_id")).isEqualTo(clientId);
        assertThat(jwt.getClaims()).doesNotContainKey("customerId");

        McpSyncClient client = connect(accessToken);
        json(call(client, "get_daily_summary", Map.of())).hasPath("$.date");

        // Harici istemci token'ı REST'te yetki taşımaz (onay gibi işlemler yalnızca web arayüzünden).
        assertThat(browser.get("/api/summary/daily", accessToken).statusCode()).isEqualTo(403);
        assertThat(browser.get("/api/auth/me", accessToken).statusCode()).isEqualTo(403);
        assertThat(browser.post("/api/approvals/1/approve", "application/json", "{}", accessToken).statusCode())
                .isEqualTo(403);

        // Yenileme: yeni erişim ve yenileme token'ı; eski yenileme token'ı ikinci kez kullanılamaz.
        String refreshed = browser.token(
                Map.of("grant_type", "refresh_token", "refresh_token", refreshToken, "client_id", clientId));
        String newRefreshToken = read(refreshed, "$.refresh_token");
        assertThat(newRefreshToken).isNotEqualTo(refreshToken);
        json(call(connect(read(refreshed, "$.access_token")), "find_product", Map.of("query", "KULAKLIK")))
                .hasPath("$.items");
        HttpResponse<String> reused = browser.tokenResponse(
                Map.of("grant_type", "refresh_token", "refresh_token", refreshToken, "client_id", clientId));
        assertThat(reused.statusCode()).isEqualTo(400);
        assertThat(read(reused.body(), "$.error")).isEqualTo("invalid_grant");
        // Yenileme token'ı başka bir istemci adına kullanılamaz.
        String otherClient = browser.register(CLAUDE_CALLBACK, "none");
        assertThat(browser.tokenResponse(Map.of("grant_type", "refresh_token", "refresh_token", newRefreshToken,
                "client_id", otherClient)).statusCode()).isEqualTo(400);
    }

    @Test
    void customerConnectionIsLimitedToTheCustomersOwnTools() {
        Browser browser = new Browser();
        String clientId = browser.register(CLAUDE_CALLBACK, "none");
        Pkce pkce = new Pkce();
        Map<String, String> callback = browser.authorize(clientId, CLAUDE_CALLBACK, pkce, "musteri1", true);
        String accessToken = read(browser.token(Map.of("grant_type", "authorization_code", "code",
                callback.get("code"), "redirect_uri", CLAUDE_CALLBACK, "client_id", clientId, "code_verifier",
                pkce.verifier)), "$.access_token");
        assertThat(((Number) decoder.decode(accessToken).getClaims().get("customerId")).longValue())
                .isEqualTo(SeedGenerator.DEMO_CUSTOMER_ID);

        McpSyncClient client = connect(accessToken);
        json(call(client, "get_order_status", Map.of("orderNo", SeedGenerator.DEMO_ORDER_NO)))
                .extractingPath("$.orderNo").isEqualTo(SeedGenerator.DEMO_ORDER_NO);
        assertThat(callError(client, "get_daily_summary", Map.of())).contains("yetkiniz yok");
    }

    @Test
    void confidentialClientUsesItsSecret() {
        Browser browser = new Browser();
        String registration = browser.registerResponse(CLAUDE_CALLBACK, "client_secret_post").body();
        String clientId = read(registration, "$.client_id");
        String secret = read(registration, "$.client_secret");
        Pkce pkce = new Pkce();
        Map<String, String> callback = browser.authorize(clientId, CLAUDE_CALLBACK, pkce, "sevkiyat", true);
        Map<String, String> exchange = new LinkedHashMap<>(Map.of("grant_type", "authorization_code", "code",
                callback.get("code"), "redirect_uri", CLAUDE_CALLBACK, "client_id", clientId, "code_verifier",
                pkce.verifier));
        exchange.put("client_secret", secret);
        String tokens = browser.token(exchange);
        assertThat(decoder.decode(read(tokens, "$.access_token")).getClaimAsString("role")).isEqualTo("DISPATCHER");
        assertThat(browser.tokenResponse(Map.of("grant_type", "refresh_token", "refresh_token",
                read(tokens, "$.refresh_token"), "client_id", clientId, "client_secret", "yanlis")).statusCode())
                .isEqualTo(401);
    }

    @Test
    void deniedConsentReturnsAccessDenied() {
        Browser browser = new Browser();
        String clientId = browser.register(CLAUDE_CALLBACK, "none");
        Map<String, String> callback = browser.authorize(clientId, CLAUDE_CALLBACK, new Pkce(), "mudur", false);
        assertThat(callback).containsEntry("error", "access_denied").doesNotContainKey("code");
    }

    @Test
    void wrongPasswordShowsTheTurkishError() {
        Browser browser = new Browser();
        String clientId = browser.register(CLAUDE_CALLBACK, "none");
        browser.get(authorizeUrl(clientId, CLAUDE_CALLBACK, new Pkce(), null));
        String csrf = browser.csrf();
        HttpResponse<String> failed = browser.postForm("/oauth2/login",
                Map.of("username", "mudur", "password", "yanlis-sifre", "_csrf", csrf));
        assertThat(failed.statusCode()).isEqualTo(302);
        assertThat(location(failed)).endsWith("/oauth2/login?error");
        assertThat(browser.get("/oauth2/login?error").body()).contains("Kullanıcı adı veya şifre hatalı.");
        // CSRF belirteci olmadan giriş formu kabul edilmez.
        assertThat(browser.postForm("/oauth2/login", Map.of("username", "mudur", "password", DEMO_PASSWORD))
                .statusCode()).isEqualTo(403);
    }

    @Test
    void registrationRejectsUnsafeRedirectUris() {
        Browser browser = new Browser();
        for (String unsafe : List.of("http://kotu.example.com/cb", "javascript:alert(1)", "https://claude.ai/cb#x")) {
            HttpResponse<String> response = browser.registerResponse(unsafe, "none");
            assertThat(response.statusCode()).as(unsafe).isEqualTo(400);
            assertThat(read(response.body(), "$.error")).isEqualTo("invalid_redirect_uri");
        }
        HttpResponse<String> unsupported = browser.registerResponse(CLAUDE_CALLBACK, "private_key_jwt");
        assertThat(read(unsupported.body(), "$.error")).isEqualTo("invalid_client_metadata");

        // Kayıt isteğindeki kapsam ve izinler yok sayılır; yanıtta sunucunun verdiği değerler döner.
        String registered = browser.post("/oauth2/register", "application/json", """
                {"client_name":"Claude","redirect_uris":["%s"],"token_endpoint_auth_method":"none",
                 "grant_types":["authorization_code","refresh_token","client_credentials"],"scope":"admin mcp"}
                """.formatted(CLAUDE_CALLBACK), null).body();
        assertThat(read(registered, "$.scope")).isEqualTo("mcp");
        assertThat(JsonPath.<List<String>>read(registered, "$.grant_types"))
                .containsExactlyInAnyOrder("authorization_code", "refresh_token");
    }

    @Test
    void authorizationChecksRedirectUriAndResource() {
        Browser browser = new Browser();
        String clientId = browser.register(CLAUDE_CALLBACK, "none");
        // Kayıtlı olmayan dönüş adresine yönlendirilmez: hata sayfada kalır.
        HttpResponse<String> foreign = browser.get(authorizeUrl(clientId, "https://kotu.example.com/cb", new Pkce(),
                MCP_RESOURCE));
        assertThat(foreign.statusCode()).isEqualTo(400);
        // Başka bir kaynak için token istenemez (RFC 8707): hata istemciye döner.
        HttpResponse<String> otherResource = browser.get(authorizeUrl(clientId, CLAUDE_CALLBACK, new Pkce(),
                "https://baska-sunucu.example.com/mcp"));
        assertThat(otherResource.statusCode()).isEqualTo(302);
        assertThat(query(location(otherResource))).containsEntry("error", "invalid_target");
        // PKCE zorunlu.
        String withoutPkce = UriComponentsBuilder.fromPath("/oauth2/authorize").queryParam("response_type", "code")
                .queryParam("client_id", clientId).queryParam("redirect_uri", CLAUDE_CALLBACK)
                .queryParam("state", "s").build().encode().toUriString();
        assertThat(query(location(browser.get(withoutPkce)))).containsEntry("error", "invalid_request");
    }

    @Test
    void localhostCallbackMayUseAnyPort() {
        Browser browser = new Browser();
        String clientId = browser.register("http://localhost:33418/callback", "none");
        Pkce pkce = new Pkce();
        Map<String, String> callback = browser.authorize(clientId, "http://localhost:51234/callback", pkce,
                "toplayici1", true);
        String tokens = browser.token(Map.of("grant_type", "authorization_code", "code", callback.get("code"),
                "redirect_uri", "http://localhost:51234/callback", "client_id", clientId, "code_verifier",
                pkce.verifier));
        assertThat(decoder.decode(read(tokens, "$.access_token")).getClaimAsString("role")).isEqualTo("PICKER");
        // Port dışında yol aynı olmalı.
        assertThat(browser.get(authorizeUrl(clientId, "http://localhost:51234/baska", new Pkce(), null))
                .statusCode()).isEqualTo(400);
    }

    @Test
    void tokensForOtherResourcesAreRejected() {
        Browser browser = new Browser();
        assertThat(browser.post("/mcp", "application/json", "{}", sign(List.of("https://baska.example.com/mcp")))
                .statusCode()).isEqualTo(401);
        assertThat(browser.post("/mcp", "application/json", "{}", sign(List.of())).statusCode()).isEqualTo(401);
        // Aynı token doğru kaynakla kabul edilir (MCP gövdesi hatalı olduğu için 401 dışında bir yanıt).
        assertThat(browser.post("/mcp", "application/json", "{}", sign(List.of(MCP_RESOURCE))).statusCode())
                .isNotEqualTo(401);
    }

    /** Yetkilendirme sunucusunun adına, doğru anahtarla imzalanmış token; yalnızca {@code aud} değişir. */
    private String sign(List<String> audience) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder().issuer(PUBLIC_URL).subject("mudur").issuedAt(now)
                .expiresAt(now.plusSeconds(600)).claim("role", "MANAGER").claim("client_id", "test-istemci");
        if (!audience.isEmpty()) {
            claims.audience(audience);
        }
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).type("JWT").build(),
                claims.build())).getTokenValue();
    }

    private static String authorizeUrl(String clientId, String redirectUri, Pkce pkce, String resource) {
        UriComponentsBuilder url = UriComponentsBuilder.fromPath("/oauth2/authorize")
                .queryParam("response_type", "code")
                .queryParam("client_id", clientId)
                .queryParam("redirect_uri", redirectUri)
                .queryParam("state", "istemci-durumu")
                .queryParam("code_challenge", pkce.challenge)
                .queryParam("code_challenge_method", "S256");
        if (resource != null) {
            url.queryParam("resource", resource);
        }
        return url.build().encode().toUriString();
    }

    private static String read(String json, String path) {
        return JsonPath.read(json, path);
    }

    private static String location(HttpResponse<?> response) {
        return response.headers().firstValue("Location").orElseThrow();
    }

    private static Map<String, String> query(String url) {
        Map<String, String> query = new LinkedHashMap<>();
        UriComponentsBuilder.fromUriString(url).build().getQueryParams().toSingleValueMap()
                .forEach((key, value) -> query.put(key,
                        value == null ? "" : URLDecoder.decode(value, StandardCharsets.UTF_8)));
        return query;
    }

    /** PKCE (S256) doğrulayıcı ve meydan okuma değeri. */
    private static final class Pkce {

        final String verifier;
        final String challenge;

        Pkce() {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256")
                        .digest(verifier.getBytes(StandardCharsets.US_ASCII));
                challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** Çerezleri saklayan, yönlendirmeleri kendisi izlemeyen tarayıcı benzeri istemci. */
    private final class Browser {

        private final HttpClient http = HttpClient.newBuilder()
                .cookieHandler(new CookieManager())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        private final String base = "http://localhost:" + port;

        String register(String redirectUri, String authMethod) {
            HttpResponse<String> response = registerResponse(redirectUri, authMethod);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
            return read(response.body(), "$.client_id");
        }

        HttpResponse<String> registerResponse(String redirectUri, String authMethod) {
            return post("/oauth2/register", "application/json", """
                    {"client_name":"Claude","redirect_uris":["%s"],"token_endpoint_auth_method":"%s",
                     "grant_types":["authorization_code","refresh_token"],"response_types":["code"]}
                    """.formatted(redirectUri.replace("\\", "\\\\").replace("\"", "\\\""), authMethod), null);
        }

        /**
         * Tarayıcıdaki akış: yetkilendirme isteği → giriş sayfası → giriş → izin sayfası → izin ver/reddet →
         * istemcinin dönüş adresi. Dönüş adresinin sorgu parametrelerini döner.
         */
        Map<String, String> authorize(String clientId, String redirectUri, Pkce pkce, String username,
                boolean approve) {
            HttpResponse<String> start = get(authorizeUrl(clientId, redirectUri, pkce, MCP_RESOURCE));
            assertThat(start.statusCode()).as(start.body()).isEqualTo(302);
            assertThat(location(start)).endsWith("/oauth2/login");

            HttpResponse<String> loggedIn = postForm("/oauth2/login",
                    Map.of("username", username, "password", DEMO_PASSWORD, "_csrf", csrf()));
            assertThat(loggedIn.statusCode()).isEqualTo(302);
            HttpResponse<String> resumed = get(location(loggedIn));
            assertThat(resumed.statusCode()).as(resumed.body()).isEqualTo(302);
            String consentUrl = location(resumed);
            assertThat(consentUrl).contains("/oauth2/consent");

            HttpResponse<String> consent = get(consentUrl);
            assertThat(consent.statusCode()).isEqualTo(200);
            assertThat(consent.body()).contains("<strong>Claude</strong> uygulaması", "İzin ver", "Reddet");
            Map<String, String> consentQuery = query(consentUrl);
            Map<String, String> form = new LinkedHashMap<>();
            form.put("client_id", clientId);
            form.put("state", consentQuery.get("state"));
            if (approve) {
                form.put("scope", consentQuery.get("scope"));
            }
            HttpResponse<String> decided = postForm("/oauth2/authorize", form);
            assertThat(decided.statusCode()).as(decided.body()).isEqualTo(302);
            String callback = location(decided);
            assertThat(callback).startsWith(redirectUri);
            return query(callback);
        }

        String csrf() {
            String page = get("/oauth2/login").body();
            Matcher matcher = CSRF.matcher(page);
            assertThat(matcher.find()).as(page).isTrue();
            return matcher.group(1);
        }

        String token(Map<String, String> parameters) {
            HttpResponse<String> response = tokenResponse(parameters);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
            return response.body();
        }

        HttpResponse<String> tokenResponse(Map<String, String> parameters) {
            return postForm("/oauth2/token", parameters);
        }

        HttpResponse<String> get(String pathOrUrl) {
            return get(pathOrUrl, null);
        }

        HttpResponse<String> get(String pathOrUrl, String bearer) {
            return send(request(pathOrUrl, bearer).GET());
        }

        HttpResponse<String> post(String path, String contentType, String body, String bearer) {
            return send(request(path, bearer).header("Content-Type", contentType)
                    .POST(HttpRequest.BodyPublishers.ofString(body)));
        }

        HttpResponse<String> postForm(String path, Map<String, String> form) {
            String body = form.entrySet().stream()
                    .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                            + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                    .collect(Collectors.joining("&"));
            return post(path, "application/x-www-form-urlencoded", body, null);
        }

        private HttpRequest.Builder request(String pathOrUrl, String bearer) {
            URI uri = pathOrUrl.startsWith("http") ? URI.create(pathOrUrl) : URI.create(base + pathOrUrl);
            // Gerçek tarayıcının Accept başlığı: Spring, JSON isteyen isteği girişten sonra dönülecek adres olarak
            // saklamaz.
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            if (bearer != null) {
                builder.header("Authorization", "Bearer " + bearer);
            }
            return builder;
        }

        private HttpResponse<String> send(HttpRequest.Builder request) {
            try {
                return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }
}
