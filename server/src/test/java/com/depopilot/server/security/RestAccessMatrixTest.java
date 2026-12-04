package com.depopilot.server.security;

import static com.depopilot.server.security.Role.CUSTOMER;
import static com.depopilot.server.security.Role.DISPATCHER;
import static com.depopilot.server.security.Role.MANAGER;
import static com.depopilot.server.security.Role.PICKER;
import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.security.oauth.OAuthProperties;
import com.depopilot.server.support.IntegrationTest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Rol × REST endpoint yetki matrisi, gerçek imzalı token'larla. İzinli istek 401/403 dışında bir yanıt alır (kayıt
 * yoksa 404 olabilir), izinsiz istek Türkçe 403, token'sız istek 401. Uygulamadaki her {@code /api} endpoint'i bu
 * matriste olmak zorundadır; tabloda olmayan istekler SecurityConfig'te reddedilir. Harici MCP istemcisine OAuth ile
 * verilen token hiçbir REST endpoint'inde yetki taşımaz (ADR-011).
 */
class RestAccessMatrixTest extends IntegrationTest {

    private static final Set<Role> ALL = Set.of(Role.values());
    private static final Set<Role> STAFF = Set.of(MANAGER, DISPATCHER);
    private static final Set<Role> WAREHOUSE = Set.of(MANAGER, DISPATCHER, PICKER);

    /** "METOT kalıp" → izinli roller. Kalıplar Spring'in kaydettiği biçimdedir. */
    static final Map<String, Set<Role>> RULES = new LinkedHashMap<>();

    static {
        RULES.put("GET /api/auth/me", ALL);
        RULES.put("GET /api/products", WAREHOUSE);
        RULES.put("GET /api/products/{sku}", WAREHOUSE);
        RULES.put("GET /api/locations", WAREHOUSE);
        RULES.put("GET /api/locations/{code}", WAREHOUSE);
        RULES.put("GET /api/stock", WAREHOUSE);
        RULES.put("GET /api/stock/products", WAREHOUSE);
        RULES.put("GET /api/stock/products/{sku}", WAREHOUSE);
        RULES.put("GET /api/stock/low", STAFF);
        RULES.put("GET /api/orders", STAFF);
        RULES.put("GET /api/orders/{orderNo}", Set.of(MANAGER, DISPATCHER, CUSTOMER));
        RULES.put("GET /api/customers", STAFF);
        RULES.put("GET /api/customers/{id}", STAFF);
        RULES.put("GET /api/vehicles", STAFF);
        RULES.put("GET /api/plans", STAFF);
        RULES.put("GET /api/plans/{id}", STAFF);
        RULES.put("GET /api/plans/{id}/geojson", STAFF);
        RULES.put("GET /api/picking/my-tasks", Set.of(PICKER));
        RULES.put("POST /api/picking/tasks/{id}/complete", Set.of(PICKER));
        RULES.put("GET /api/summary/daily", STAFF);
        RULES.put("GET /api/audit", Set.of(MANAGER));
        RULES.put("GET /api/approvals", Set.of(MANAGER));
        RULES.put("GET /api/approvals/{id}", Set.of(MANAGER));
        RULES.put("POST /api/approvals/{id}/approve", Set.of(MANAGER));
        RULES.put("POST /api/approvals/{id}/reject", Set.of(MANAGER));
        // Yalnızca dev/demo profilinde var; burada müdür için 404, diğerleri için 403.
        RULES.put("POST /api/admin/demo/reset", Set.of(MANAGER));
        RULES.put("GET /api/admin/clock", Set.of(MANAGER));
        RULES.put("POST /api/admin/clock/advance", Set.of(MANAGER));
        RULES.put("POST /api/admin/clock/reset", Set.of(MANAGER));
        RULES.put("POST /api/admin/simulator/orders", Set.of(MANAGER));
        RULES.put("POST /api/admin/simulator/deliveries", Set.of(MANAGER));
        // Tabloda olmayanlar herkese kapalı.
        RULES.put("GET /api/yok", Set.of());
        RULES.put("POST /api/plans", Set.of());
        RULES.put("DELETE /api/orders/{orderNo}", Set.of());
    }

    /** Kimlik istemeyen endpoint'ler. */
    static final Set<String> PUBLIC = Set.of("POST /api/auth/login", "GET /.well-known/jwks.json");

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JwtTokenService tokens;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Autowired
    private JwtEncoder encoder;

    @Autowired
    private OAuthProperties oauth;

    @Test
    void everyEndpointIsInTheMatrix() {
        Set<String> registered = mappings.getHandlerMethods().keySet().stream()
                .flatMap(info -> info.getMethodsCondition().getMethods().stream()
                        .flatMap(method -> info.getPatternValues().stream().map(p -> method + " " + p)))
                .filter(key -> key.contains(" /api/") || key.contains(" /.well-known/"))
                .collect(Collectors.toSet());
        assertThat(registered).isNotEmpty();
        Set<String> known = new HashSet<>(RULES.keySet());
        known.addAll(PUBLIC);
        assertThat(known).containsAll(registered);
    }

    static Stream<Arguments> cases() {
        return RULES.entrySet().stream().flatMap(rule -> Arrays.stream(Role.values())
                .map(role -> Arguments.of(rule.getKey(), role, rule.getValue().contains(role))));
    }

    @ParameterizedTest(name = "{0} / {1} → {2}")
    @MethodSource("cases")
    void accessFollowsTheMatrix(String endpoint, Role role, boolean allowed) {
        MvcTestResult result = request(endpoint, tokens.issue(user(role)).value());
        int status = result.getResponse().getStatus();
        if (allowed) {
            assertThat(status).as("%s / %s", endpoint, role).isNotIn(401, 403);
        } else {
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN)
                    .bodyJson().extractingPath("$.detail").isEqualTo("Bu işlem için yetkiniz yok.");
        }
    }

    static Stream<Arguments> externalClientCases() {
        return RULES.keySet().stream().flatMap(endpoint -> Arrays.stream(Role.values())
                .map(role -> Arguments.of(endpoint, role)));
    }

    /** Claude veya ChatGPT'ye verilen token yalnızca /mcp içindir; müdür rolünde de REST'te 403 alır. */
    @ParameterizedTest(name = "{0} / {1}")
    @MethodSource("externalClientCases")
    void externalClientTokensHaveNoRestAccess(String endpoint, Role role) {
        MvcTestResult result = request(endpoint, externalClientToken(user(role)));
        assertThat(result).hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson().extractingPath("$.detail").isEqualTo("Bu işlem için yetkiniz yok.");
    }

    static Stream<String> protectedEndpoints() {
        return RULES.keySet().stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("protectedEndpoints")
    void requestsWithoutTokenAreUnauthorized(String endpoint) {
        MvcTestResult result = request(endpoint, null);
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson().extractingPath("$.detail").isEqualTo("Bu işlem için oturum açmanız gerekiyor.");
        assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
    }

    @Test
    void publicEndpointsNeedNoToken() {
        assertThat(mvc.get().uri("/actuator/health")).hasStatusOk();
        assertThat(mvc.get().uri("/.well-known/jwks.json")).hasStatusOk();
        assertThat(mvc.post().uri("/api/auth/login").contentType("application/json")
                .content("{\"username\":\"yok\",\"password\":\"yanlis\"}"))
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private MvcTestResult request(String endpoint, String token) {
        String[] parts = endpoint.split(" ", 2);
        String path = parts[1].replaceAll("\\{[^}]+}", "1");
        var request = mvc.method(HttpMethod.valueOf(parts[0])).uri(path);
        if (token != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return request.exchange();
    }

    /** Yetkilendirme sunucusunun ürettiği biçimde token: {@code iss} sunucu adresi, {@code aud} MCP kaynağı. */
    private String externalClientToken(CurrentUser user) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(oauth.issuer())
                .audience(Collections.singletonList(oauth.mcpResource()))
                .subject(user.username())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .claim(JwtClaims.ROLE, user.role().name())
                .claim(JwtClaims.CLIENT_ID, "matris-istemci");
        if (user.customerId() != null) {
            claims.claim(JwtClaims.CUSTOMER_ID, user.customerId());
        }
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).type("JWT").build(),
                claims.build())).getTokenValue();
    }

    private static CurrentUser user(Role role) {
        return role == CUSTOMER ? CurrentUser.customer("matris-musteri", 1L) : new CurrentUser("matris", role, null);
    }
}
