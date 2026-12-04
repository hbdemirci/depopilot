package com.depopilot.server.security.oauth;

import com.depopilot.server.security.AppUserRepository;
import java.time.Clock;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientRegistrationAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.DelegatingOAuth2TokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.JwtGenerator;
import org.springframework.security.oauth2.server.authorization.web.authentication.OAuth2AuthorizationCodeRequestAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Harici MCP istemcileri (Claude, ChatGPT, Claude Code ...) için OAuth 2.1 yetkilendirme sunucusu (spec 15, ADR-011).
 * Kullanıcı istemcide "Bağlan" der; DepoPilot giriş sayfasında kendi hesabıyla girer, izin verir; istemci kendi
 * aboneliğiyle, kullanıcının rolüyle sınırlı bir token alır. Ücretli LLM anahtarı gerekmez.
 *
 * <p>İki filtre zinciri eklenir, ikisi de durumludur (HTTP oturumu) ve mevcut durumsuz API zincirinden
 * ({@code SecurityConfig}) önce gelir:
 * <ol>
 * <li>Yetkilendirme sunucusu uç noktaları: metadata, {@code /oauth2/register} (açık dinamik kayıt),
 * {@code /oauth2/authorize}, {@code /oauth2/token}, {@code /oauth2/jwks}, {@code /oauth2/revoke} ...</li>
 * <li>Türkçe giriş ve izin sayfaları ({@link OAuthPagesController}).</li>
 * </ol>
 * Spring'in varsayılanlarından ayrılan noktalar (public istemciye yenileme token'ı, {@code aud} = MCP kaynağı,
 * {@code localhost} yönlendirmeleri, kapsamsız istek) ilgili sınıflarda açıklanmıştır.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OAuthProperties.class)
class AuthorizationServerConfig {

    static final String LOGIN_PAGE = "/oauth2/login";
    static final String CONSENT_PAGE = "/oauth2/consent";

    @Bean
    AuthorizationServerSettings authorizationServerSettings(OAuthProperties properties) {
        return AuthorizationServerSettings.builder().issuer(properties.issuer()).build();
    }

    @Bean
    RegisteredClientRepository registeredClientRepository(JdbcTemplate jdbc) {
        return new JdbcRegisteredClientRepository(jdbc);
    }

    @Bean
    OAuth2AuthorizationService oauth2AuthorizationService(JdbcTemplate jdbc, RegisteredClientRepository clients) {
        return new JdbcOAuth2AuthorizationService(jdbc, clients);
    }

    @Bean
    OAuth2AuthorizationConsentService oauth2AuthorizationConsentService(JdbcTemplate jdbc,
            RegisteredClientRepository clients) {
        return new JdbcOAuth2AuthorizationConsentService(jdbc, clients);
    }

    @Bean
    @Order(1)
    SecurityFilterChain authorizationServerSecurityFilterChain(HttpSecurity http, OAuthProperties properties,
            AuthorizationServerSettings settings, JwtEncoder jwtEncoder, AppUserRepository users,
            RegisteredClientRepository clients) throws Exception {
        // Token süreleri gerçek saatle (simülasyon saatiyle değil), web token'larında olduğu gibi (ADR-006).
        Clock clock = Clock.systemUTC();
        JwtGenerator accessTokens = new JwtGenerator(jwtEncoder);
        accessTokens.setJwtCustomizer(new McpAccessTokenCustomizer(users, properties));
        var tokenGenerator = new DelegatingOAuth2TokenGenerator(accessTokens, new RotatingRefreshTokenGenerator(clock));

        http.oauth2AuthorizationServer(server -> {
            http.securityMatcher(server.getEndpointsMatcher());
            server.tokenGenerator(tokenGenerator)
                    .clientAuthentication(client -> client
                            .authenticationConverter(new PublicClientRefreshAuthentication.Converter())
                            .authenticationProvider(new PublicClientRefreshAuthentication.Provider(clients)))
                    .authorizationEndpoint(authorize -> authorize
                            .consentPage(CONSENT_PAGE)
                            .authorizationRequestConverters(converters -> converters.replaceAll(converter ->
                                    converter instanceof OAuth2AuthorizationCodeRequestAuthenticationConverter
                                            ? McpAuthorizationRequests.withDefaultScope(converter)
                                            : converter))
                            .authenticationProviders(providers -> providers.forEach(provider -> {
                                if (provider instanceof OAuth2AuthorizationCodeRequestAuthenticationProvider codes) {
                                    codes.setAuthenticationValidator(McpAuthorizationRequests.validator(properties));
                                }
                            })))
                    .clientRegistrationEndpoint(registration -> registration
                            .openRegistrationAllowed(true)
                            .authenticationProviders(providers -> providers.forEach(provider -> {
                                if (provider instanceof OAuth2ClientRegistrationAuthenticationProvider registrations) {
                                    registrations.setRegisteredClientConverter(
                                            McpClientRegistrations.converter(properties, clock));
                                    registrations.setAuthenticationValidator(McpClientRegistrations.validator());
                                }
                            })))
                    .authorizationServerMetadataEndpoint(metadata -> metadata
                            .authorizationServerMetadataCustomizer(builder -> builder
                                    .grantTypes(grantTypes -> {
                                        grantTypes.clear();
                                        grantTypes.add(AuthorizationGrantType.AUTHORIZATION_CODE.getValue());
                                        grantTypes.add(AuthorizationGrantType.REFRESH_TOKEN.getValue());
                                    })
                                    .tokenEndpointAuthenticationMethods(methods -> {
                                        methods.clear();
                                        methods.addAll(List.of(ClientAuthenticationMethod.NONE.getValue(),
                                                ClientAuthenticationMethod.CLIENT_SECRET_BASIC.getValue(),
                                                ClientAuthenticationMethod.CLIENT_SECRET_POST.getValue()));
                                    })
                                    .scope(OAuthProperties.MCP_SCOPE)
                                    .tlsClientCertificateBoundAccessTokens(false)));
        });
        http.authorizeHttpRequests(authorize -> authorize
                        // Açık dinamik kayıt: istemci önceden kayıt yapmadan bağlanır. Kayıt yetki vermez.
                        .requestMatchers(HttpMethod.POST, settings.getClientRegistrationEndpoint()).permitAll()
                        .anyRequest().authenticated())
                // Oturumu olmayan kullanıcı yetkilendirme isteğinde Türkçe giriş sayfasına gider.
                .exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
                        new LoginUrlAuthenticationEntryPoint(LOGIN_PAGE),
                        PathPatternRequestMatcher.withDefaults().matcher(settings.getAuthorizationEndpoint())));
        return http.build();
    }

    /**
     * Giriş ve izin sayfaları. Web arayüzündeki girişle aynı kullanıcılar ve şifreler; bilinmeyen kullanıcı, yanlış
     * şifre ve pasif kullanıcı aynı hatayı verir. Form CSRF korumalıdır.
     */
    @Bean
    @Order(2)
    SecurityFilterChain oauthLoginSecurityFilterChain(HttpSecurity http, AppUserRepository users,
            PasswordEncoder passwordEncoder) throws Exception {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService(users));
        provider.setPasswordEncoder(passwordEncoder);
        http.securityMatcher(LOGIN_PAGE, CONSENT_PAGE)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(LOGIN_PAGE).permitAll()
                        .anyRequest().authenticated())
                .authenticationProvider(provider)
                .formLogin(form -> form
                        .loginPage(LOGIN_PAGE)
                        .failureUrl(LOGIN_PAGE + "?error")
                        .defaultSuccessUrl(LOGIN_PAGE + "?done"))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint(LOGIN_PAGE)));
        return http.build();
    }

    /**
     * Spring'in {@link User} sınıfı kullanılır: oturumdaki kimlik yetkilendirme kaydıyla birlikte veritabanına JSON
     * olarak yazılır ve Spring Security yalnızca kendi tanıdığı sınıfları geri okur.
     */
    static UserDetailsService userDetailsService(AppUserRepository users) {
        return username -> users.findByUsername(username.strip())
                .map(user -> User.withUsername(user.getUsername())
                        .password(user.getPasswordHash())
                        .roles(user.getRole().name())
                        .disabled(!user.isActive())
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException("Kullanıcı bulunamadı"));
    }
}
