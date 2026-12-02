package com.depopilot.server.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.simulator.seed.SeedGenerator;
import com.depopilot.server.support.SeededIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.PlainHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.io.UnsupportedEncodingException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Giriş, token içeriği, JWKS ve geçersiz token'lar; demo kullanıcılarıyla (şifre {@value #PASSWORD}). */
class AuthApiTest extends SeededIntegrationTest {

    private static final String PASSWORD = DEMO_PASSWORD;
    private static final String SUMMARY = "/api/summary/daily";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JwtDecoder decoder;

    @Autowired
    private JwtEncoder encoder;

    @Autowired
    private JwtProperties properties;

    @Autowired
    private RSAKey signingKey;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void managerLogsInAndUsesTheToken() {
        MvcTestResult login = login("mudur", PASSWORD);
        assertThat(login).hasStatusOk().headers().hasValue(HttpHeaders.CACHE_CONTROL, "no-store");
        var body = assertThat(login).bodyJson();
        body.extractingPath("$.tokenType").isEqualTo("Bearer");
        body.extractingPath("$.expiresIn").isEqualTo(8 * 3600);
        body.extractingPath("$.user.username").isEqualTo("mudur");
        body.extractingPath("$.user.role").isEqualTo("MANAGER");
        body.extractingPath("$.user.roleLabel").isEqualTo("Depo müdürü");

        String token = token(login);
        Jwt jwt = decoder.decode(token);
        assertThat(jwt.getSubject()).isEqualTo("mudur");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("MANAGER");
        assertThat(jwt.getClaims()).doesNotContainKey("customerId").doesNotContainKey("name");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("depopilot");
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofHours(8));
        assertThat(jwt.getHeaders()).containsEntry("alg", "RS256").containsEntry("kid", signingKey.getKeyID());

        assertThat(get(SUMMARY, token)).hasStatusOk();
        assertThat(get("/api/auth/me", token)).hasStatusOk().bodyJson().extractingPath("$.username")
                .isEqualTo("mudur");
    }

    @Test
    void customerTokenCarriesCustomerIdAndSeesOnlyOwnOrders() {
        String token = token(login("musteri1", PASSWORD));
        Jwt jwt = decoder.decode(token);
        assertThat(jwt.getClaimAsString("role")).isEqualTo("CUSTOMER");
        assertThat(((Number) jwt.getClaims().get("customerId")).longValue())
                .isEqualTo(SeedGenerator.DEMO_CUSTOMER_ID);

        assertThat(get("/api/orders/" + SeedGenerator.DEMO_ORDER_NO, token)).hasStatusOk()
                .bodyJson().extractingPath("$.customer.name").isEqualTo("Deniz Aksoy");
        String othersOrder = jdbc.queryForObject(
                "select order_no from customer_order where customer_id <> ? order by id limit 1", String.class,
                SeedGenerator.DEMO_CUSTOMER_ID);
        assertThat(get("/api/orders/" + othersOrder, token)).hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.detail").isEqualTo("Sipariş bulunamadı: " + othersOrder);
        assertThat(get("/api/orders", token)).hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson().extractingPath("$.detail").isEqualTo("Bu işlem için yetkiniz yok.");
    }

    @Test
    void wrongCredentialsGiveTheSameMessage() {
        String message = "Kullanıcı adı veya şifre hatalı.";
        assertThat(login("mudur", "yanlis-sifre")).hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson().extractingPath("$.detail").isEqualTo(message);
        assertThat(login("olmayan-kullanici", PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson().extractingPath("$.detail").isEqualTo(message);

        jdbc.update("update app_user set active = false where username = 'toplayici2'");
        try {
            assertThat(login("toplayici2", PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED)
                    .bodyJson().extractingPath("$.detail").isEqualTo(message);
        } finally {
            jdbc.update("update app_user set active = true where username = 'toplayici2'");
        }
    }

    @Test
    void malformedLoginRequestsAreBadRequests() {
        assertThat(mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\" \",\"password\":\"x\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.detail").isEqualTo("Kullanıcı adı boş olamaz.");
        assertThat(mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{bozuk"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.detail").asString().contains("JSON");
    }

    @Test
    void invalidTokensAreRejected() throws Exception {
        String invalid = "Oturumunuz geçersiz veya süresi dolmuş. Lütfen yeniden giriş yapın.";
        CurrentUser manager = new CurrentUser("mudur", Role.MANAGER, null);

        assertThat(get(SUMMARY, "bozuk.token")).hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson().extractingPath("$.detail").isEqualTo(invalid);

        // Süresi dolmuş: 9 saat önce üretilmiş 8 saatlik token.
        var expired = new JwtTokenService(encoder, properties,
                Clock.fixed(Instant.now().minus(Duration.ofHours(9)), ZoneOffset.UTC)).issue(manager).value();
        MvcTestResult expiredResult = get(SUMMARY, expired);
        assertThat(expiredResult).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(expiredResult.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).contains("invalid_token");

        // Başka bir anahtarla imzalanmış, claim'leri geçerli token.
        RSAKey foreignKey = JwtKeys.generate();
        assertThat(get(SUMMARY, sign(foreignKey, "depopilot", "MANAGER"))).hasStatus(HttpStatus.UNAUTHORIZED);
        // Doğru anahtar ama yanlış issuer ya da bilinmeyen rol.
        assertThat(get(SUMMARY, sign(signingKey, "baska-sistem", "MANAGER"))).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(get(SUMMARY, sign(signingKey, "depopilot", "ADMIN"))).hasStatus(HttpStatus.UNAUTHORIZED);
        // İmzasız ("alg": "none") token.
        String unsigned = new PlainJWT(new PlainHeader.Builder().type(JOSEObjectType.JWT).build(),
                claims("depopilot", "MANAGER")).serialize();
        assertThat(get(SUMMARY, unsigned)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void jwksPublishesOnlyThePublicKey() {
        var jwks = assertThat(mvc.get().uri("/.well-known/jwks.json")).hasStatusOk().bodyJson();
        jwks.extractingPath("$.keys.length()").isEqualTo(1);
        jwks.extractingPath("$.keys[0].kty").isEqualTo("RSA");
        jwks.extractingPath("$.keys[0].alg").isEqualTo("RS256");
        jwks.extractingPath("$.keys[0].use").isEqualTo("sig");
        jwks.extractingPath("$.keys[0].kid").isEqualTo(signingKey.getKeyID());
        jwks.doesNotHavePath("$.keys[0].d");
        jwks.doesNotHavePath("$.keys[0].p");
        jwks.doesNotHavePath("$.keys[0].q");
    }

    private MvcTestResult login(String username, String password) {
        return mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password))
                .exchange();
    }

    private static String token(MvcTestResult login) {
        try {
            return JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private MvcTestResult get(String path, String token) {
        return mvc.get().uri(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private static String sign(RSAKey key, String issuer, String role) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                claims(issuer, role));
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private static JWTClaimsSet claims(String issuer, String role) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject("mudur")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(600)))
                .claim("role", role)
                .build();
    }
}
