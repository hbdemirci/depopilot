package com.depopilot.server.security;

import static com.depopilot.server.security.Role.CUSTOMER;
import static com.depopilot.server.security.Role.DISPATCHER;
import static com.depopilot.server.security.Role.MANAGER;
import static com.depopilot.server.security.Role.PICKER;

import com.depopilot.server.security.oauth.OAuthProperties;
import jakarta.servlet.DispatcherType;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * HTTP güvenliği. Durumsuz (session yok, CSRF yok); kimlik yalnızca {@code Authorization: Bearer <JWT>} ile.
 *
 * <p>REST yetkileri burada tek tabloda tanımlıdır ve tabloda olmayan her istek reddedilir ({@code denyAll}); yeni bir
 * endpoint eklendiğinde buraya ve {@code RestAccessMatrixTest}'e eklenmelidir. {@code /mcp} için yalnızca kimlik
 * doğrulama istenir; tool bazında rol kontrolü her tool'un başındaki {@link AccessGuard} çağrısıdır.
 *
 * <p>Harici MCP istemcilerine (Claude, ChatGPT) OAuth ile verilen token'lar yalnızca {@code /mcp} içindir: REST'te
 * rol yetkisi taşımaz, her REST isteği 403 alır (onay gibi işlemler yalnızca web arayüzünden). Yetkilendirme
 * sunucusu ve giriş sayfası bu zincirden önce gelen kendi zincirlerindedir ({@code AuthorizationServerConfig},
 * ADR-011). {@code /.well-known/oauth-protected-resource} (RFC 9728) MCP istemcisine yetkilendirme sunucusunu
 * gösterir; 401 yanıtları bu adresi {@code WWW-Authenticate} başlığında verir.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    static final String JWKS_PATH = "/.well-known/jwks.json";

    @Bean
    @Order(3)
    SecurityFilterChain securityFilterChain(HttpSecurity http, ProblemSecurityHandlers handlers,
            OAuthProperties oauth) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        // Herkese açık
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, JWKS_PATH).permitAll()
                        // Giriş yapmış herkes
                        .requestMatchers(HttpMethod.GET, "/api/auth/me").hasAnyRole(names(Role.values()))
                        .requestMatchers("/mcp", "/mcp/**").authenticated()
                        // Depo verisi (toplayıcı ürün ve raf arar)
                        .requestMatchers(HttpMethod.GET, "/api/stock/low").hasAnyRole(names(MANAGER, DISPATCHER))
                        .requestMatchers(HttpMethod.GET, "/api/products/**", "/api/locations/**", "/api/stock/**")
                        .hasAnyRole(names(MANAGER, DISPATCHER, PICKER))
                        // Sipariş ayrıntısı: müşteri yalnızca kendi siparişini görür (OrderService.getVisibleOrder)
                        .requestMatchers(HttpMethod.GET, "/api/orders/*").hasAnyRole(names(MANAGER, DISPATCHER, CUSTOMER))
                        .requestMatchers(HttpMethod.GET, "/api/orders", "/api/customers/**", "/api/vehicles/**",
                                "/api/plans/**", "/api/summary/**")
                        .hasAnyRole(names(MANAGER, DISPATCHER))
                        // Toplayıcı ekranı: yalnızca kendi görevleri (PickingService)
                        .requestMatchers(HttpMethod.GET, "/api/picking/my-tasks").hasRole(PICKER.name())
                        .requestMatchers(HttpMethod.POST, "/api/picking/tasks/*/complete").hasRole(PICKER.name())
                        // Yalnızca müdür
                        .requestMatchers(HttpMethod.GET, "/api/audit/**").hasRole(MANAGER.name())
                        // Onay ve red yalnızca müdür, yalnızca REST (spec 10); MCP'de onay tool'u yoktur
                        .requestMatchers(HttpMethod.GET, "/api/approvals", "/api/approvals/*").hasRole(MANAGER.name())
                        .requestMatchers(HttpMethod.POST, "/api/approvals/*/approve", "/api/approvals/*/reject")
                        .hasRole(MANAGER.name())
                        .requestMatchers("/api/admin/**").hasRole(MANAGER.name())
                        .anyRequest().denyAll())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter(oauth.issuer())))
                        .protectedResourceMetadata(metadata -> metadata.protectedResourceMetadataCustomizer(
                                builder -> builder
                                        .resource(oauth.mcpResource())
                                        .authorizationServer(oauth.issuer())
                                        .scope(OAuthProperties.MCP_SCOPE)
                                        .resourceName("DepoPilot")
                                        .tlsClientCertificateBoundAccessTokens(false)))
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers));
        return http.build();
    }

    /**
     * {@code role} claim'i → {@code ROLE_<ROL>} yetkisi; kullanıcı adı {@code sub}. Harici istemci token'ı
     * ({@code iss} = yetkilendirme sunucusu) REST yetkisi almaz; {@code /mcp} yalnızca kimlik ister ve tool'lar rolü
     * token'dan {@link AccessGuard} ile okur.
     */
    static JwtAuthenticationConverter jwtAuthenticationConverter(String oauthIssuer) {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName(JwtClaims.ROLE);
        roles.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> none = List.of();
            return oauthIssuer.equals(jwt.getClaimAsString(JwtClaimNames.ISS)) ? none : roles.convert(jwt);
        });
        return converter;
    }

    private static String[] names(Role... roles) {
        return Arrays.stream(roles).map(Role::name).toArray(String[]::new);
    }
}
