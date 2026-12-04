package com.depopilot.server.security.oauth;

import com.depopilot.server.security.AppUser;
import com.depopilot.server.security.AppUserRepository;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

/**
 * Yetkilendirme sunucusunun Türkçe giriş ve izin sayfaları. Sunucu tarafında üretilen sade HTML'dir (şablon motoru
 * yok); kullanıcıdan ve istemciden gelen her değer HTML'e kaçışlanarak yazılır. React arayüzünden bağımsızdır:
 * istemci (Claude, ChatGPT ...) bu sayfaları tarayıcıda açar.
 */
@RestController
class OAuthPagesController {

    private final RegisteredClientRepository clients;
    private final AppUserRepository users;
    private final AuthorizationServerSettings settings;

    OAuthPagesController(RegisteredClientRepository clients, AppUserRepository users,
            AuthorizationServerSettings settings) {
        this.clients = clients;
        this.users = users;
        this.settings = settings;
    }

    @GetMapping(AuthorizationServerConfig.LOGIN_PAGE)
    ResponseEntity<String> login(CsrfToken csrf, @RequestParam(required = false) String error,
            @RequestParam(required = false) String done) {
        if (done != null) {
            return page(HttpStatus.OK, "Giriş yapıldı", """
                    <h1>Giriş yapıldı</h1>
                    <p>Bu pencereyi kapatıp yapay zekâ uygulamanıza dönebilirsiniz.</p>
                    """);
        }
        String errorBox = error == null ? "" : """
                <p class="error" role="alert">Kullanıcı adı veya şifre hatalı.</p>
                """;
        return page(HttpStatus.OK, "Giriş", """
                <h1>DepoPilot'a giriş</h1>
                <p class="lead">Yapay zekâ uygulamanızı (Claude, ChatGPT ...) DepoPilot hesabınıza bağlamak için
                web arayüzündeki kullanıcı adı ve şifrenizle giriş yapın.</p>
                %s
                <form method="post" action="%s">
                  <label>Kullanıcı adı <input name="username" autocomplete="username" required autofocus></label>
                  <label>Şifre <input type="password" name="password" autocomplete="current-password" required>
                  </label>
                  <input type="hidden" name="%s" value="%s">
                  <button type="submit">Giriş yap</button>
                </form>
                <p class="note">Bağlanan uygulama yalnızca rolünüzün izin verdiği işlemleri yapabilir. Plan, iptal
                ve stok düzeltme gibi değiştirici işlemler yine müdür onayına düşer.</p>
                """.formatted(errorBox, AuthorizationServerConfig.LOGIN_PAGE, htmlEscape(csrf.getParameterName()),
                htmlEscape(csrf.getToken())));
    }

    /**
     * İzin ekranı. "İzin ver" kapsamları gönderir; "Reddet" kapsamsız gönderir ve istemciye {@code access_denied}
     * döner. Form doğrudan yetkilendirme uç noktasına gider; {@code state} sunucunun ürettiği tek kullanımlık
     * değerdir (CSRF yerine geçer).
     */
    @GetMapping(AuthorizationServerConfig.CONSENT_PAGE)
    ResponseEntity<String> consent(Principal principal,
            @RequestParam(name = OAuth2ParameterNames.CLIENT_ID) String clientId,
            @RequestParam(name = OAuth2ParameterNames.SCOPE, defaultValue = "") String scope,
            @RequestParam(name = OAuth2ParameterNames.STATE) String state) {
        RegisteredClient client = clients.findByClientId(clientId);
        if (client == null) {
            return page(HttpStatus.BAD_REQUEST, "Uygulama bulunamadı", """
                    <h1>Uygulama bulunamadı</h1>
                    <p>Bağlanmak isteyen uygulama kayıtlı değil. Bağlantıyı uygulamanızdan yeniden başlatın.</p>
                    """);
        }
        AppUser user = users.findByUsername(principal.getName()).orElse(null);
        String who = user == null ? htmlEscape(principal.getName())
                : "%s (%s)".formatted(htmlEscape(user.getFullName()), htmlEscape(user.getRole().label()));
        Set<String> scopes = Arrays.stream(scope.split(" ")).filter(s -> !s.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        String scopeItems = scopes.stream().map(s -> "<li>" + describe(s) + "</li>").collect(Collectors.joining());
        String scopeInputs = scopes.stream()
                .map(s -> "<input type=\"hidden\" name=\"scope\" value=\"%s\">".formatted(htmlEscape(s)))
                .collect(Collectors.joining());
        String common = """
                <input type="hidden" name="client_id" value="%s">
                <input type="hidden" name="state" value="%s">
                """.formatted(htmlEscape(clientId), htmlEscape(state));
        String authorize = settings.getAuthorizationEndpoint();
        return page(HttpStatus.OK, "İzin", """
                <h1>Bağlantı izni</h1>
                <p class="lead"><strong>%s</strong> uygulaması DepoPilot hesabınıza bağlanmak istiyor.</p>
                <p>Hesap: %s</p>
                <p>Bu uygulama şunları yapabilecek:</p>
                <ul>%s</ul>
                <p class="note">İzin verirseniz %s adresine yönlendirileceksiniz. İzni istediğiniz zaman geri
                alabilirsiniz: uygulamadaki bağlantıyı kaldırın; yenileme token'ı en geç süresi dolunca geçersiz
                olur.</p>
                <div class="actions">
                  <form method="post" action="%s">%s%s<button type="submit">İzin ver</button></form>
                  <form method="post" action="%s">%s<button type="submit" class="secondary">Reddet</button></form>
                </div>
                """.formatted(htmlEscape(client.getClientName()), who, scopeItems, redirectTargets(client),
                authorize, common, scopeInputs, authorize, common));
    }

    private static String describe(String scope) {
        if (OAuthProperties.MCP_SCOPE.equals(scope)) {
            return "Rolünüzün izin verdiği DepoPilot tool'larını sizin adınıza çağırmak: depo, stok, sipariş ve "
                    + "sevkiyat bilgilerini okumak; değiştirici işlemler için onay talebi açmak. Onay vermek yalnızca "
                    + "web arayüzünden yapılır.";
        }
        return htmlEscape(scope);
    }

    /** İstemcinin dönüş adreslerinin sunucu adları (ör. claude.ai) ya da masaüstü uygulaması şemaları. */
    private static String redirectTargets(RegisteredClient client) {
        return client.getRedirectUris().stream()
                .map(uri -> {
                    URI parsed = URI.create(uri);
                    return parsed.getHost() != null ? parsed.getHost() : parsed.getScheme() + ":";
                })
                .distinct()
                .map(target -> "<strong>" + htmlEscape(target) + "</strong>")
                .collect(Collectors.joining(", "));
    }

    private static ResponseEntity<String> page(HttpStatus status, String title, String body) {
        String html = """
                <!doctype html>
                <html lang="tr">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>DepoPilot · %s</title>
                <style>
                  body { font-family: system-ui, sans-serif; background: #f4f5f7; color: #1d2330; margin: 0; }
                  main { max-width: 26rem; margin: 3rem auto; background: #fff; padding: 2rem; border-radius: 12px;
                         box-shadow: 0 1px 4px rgba(0,0,0,.12); }
                  h1 { font-size: 1.4rem; margin-top: 0; }
                  label { display: block; margin: 1rem 0 .25rem; font-weight: 600; }
                  input:not([type=hidden]) { display: block; width: 100%%; box-sizing: border-box; padding: .6rem;
                         margin-top: .25rem; border: 1px solid #c4c9d4; border-radius: 6px; font: inherit; }
                  button { margin-top: 1.25rem; padding: .65rem 1.2rem; border: 0; border-radius: 6px;
                         background: #1f5fbf; color: #fff; font: inherit; font-weight: 600; cursor: pointer; }
                  button.secondary { background: #e3e6ec; color: #1d2330; }
                  .actions { display: flex; gap: .75rem; }
                  .lead { color: #3a4252; }
                  .note { color: #5b6475; font-size: .9rem; }
                  .error { background: #fdecea; color: #8a1c13; padding: .6rem .8rem; border-radius: 6px; }
                </style>
                </head>
                <body><main>
                %s
                </main></body>
                </html>
                """.formatted(htmlEscape(title), body);
        return ResponseEntity.status(status)
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore())
                .body(html);
    }

    /** Yalnızca HTML'de anlamı olan karakterler kaçışlanır; Türkçe harfler UTF-8 olarak kalır. */
    private static String htmlEscape(String value) {
        return HtmlUtils.htmlEscape(value, StandardCharsets.UTF_8.name());
    }
}
