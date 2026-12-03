package com.depopilot.server.security;

import static com.depopilot.server.security.Role.CUSTOMER;
import static com.depopilot.server.security.Role.DISPATCHER;
import static com.depopilot.server.security.Role.MANAGER;
import static com.depopilot.server.security.Role.PICKER;

import jakarta.servlet.DispatcherType;
import java.util.Arrays;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * HTTP güvenliği. Durumsuz (session yok, CSRF yok); kimlik yalnızca {@code Authorization: Bearer <JWT>} ile.
 *
 * <p>REST yetkileri burada tek tabloda tanımlıdır ve tabloda olmayan her istek reddedilir ({@code denyAll}); yeni bir
 * endpoint eklendiğinde buraya ve {@code RestAccessMatrixTest}'e eklenmelidir. {@code /mcp} için yalnızca kimlik
 * doğrulama istenir; tool bazında rol kontrolü her tool'un başındaki {@link AccessGuard} çağrısıdır.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    static final String JWKS_PATH = "/.well-known/jwks.json";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ProblemSecurityHandlers handlers) throws Exception {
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
                        .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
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
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers));
        return http.build();
    }

    /** {@code role} claim'i → {@code ROLE_<ROL>} yetkisi; kullanıcı adı {@code sub}. */
    static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(JwtClaims.ROLE);
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    private static String[] names(Role... roles) {
        return Arrays.stream(roles).map(Role::name).toArray(String[]::new);
    }
}
