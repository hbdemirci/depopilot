# ADR-011: Harici MCP istemcileri için OAuth 2.1 ("Kendi AI'ını bağla")

- Durum: Kabul edildi
- Tarih: 2026-12-04
- İlgili: PROJE_SPEC Bölüm 15 (OAuth 2.1 + Spring Authorization Server), 9; ADR-004, ADR-006, ADR-008

## Bağlam

Kullanıcılar DepoPilot'u kendi yapay zekâ abonelikleriyle sohbetle yönetebilmeli: Claude (web, Desktop, mobil),
Claude Code ve ChatGPT, DepoPilot MCP sunucusuna bağlanmalı. Platform bunun için LLM API anahtarı ödememeli.
Sitedeki asistan (`assistant`, ADR-008) yerinde kalır; bu ADR ondan bağımsız ikinci bir yol ekler.

Bu istemcilerin beklediği akış MCP yetkilendirme belirtimidir:

- **Keşif:** 401 yanıtında `WWW-Authenticate: Bearer resource_metadata="..."`. Korunan kaynak metadata'sı
  (RFC 9728) yetkilendirme sunucusunu gösterir. Yetkilendirme sunucusu metadata'sı (RFC 8414) uç noktaları ve
  `code_challenge_methods_supported: ["S256"]` değerini içerir.
- **İstemci kaydı:** önceden kayıt, Client ID Metadata Document (CIMD) ya da dinamik kayıt (DCR, RFC 7591).
  Claude ve ChatGPT, sunucu CIMD'yi ilan etmezse DCR'ye düşer. DCR, MCP belirtiminin 2026-07-28 sürümünde
  "deprecated" olarak işaretlendi; belirtim desteğin en az 12 ay süreceğini söylüyor.
- **Yetkilendirme kodu + PKCE (S256), `resource` parametresi (RFC 8707).** Sunucu, token'ın kendisi için verildiğini
  `aud` claim'inden doğrulamak zorunda.
- **İstemcilerin özellikleri:**
  - Claude bulut üzerinden bağlanır: HTTPS ve 443 portu gerekir. Dönüş adresi
    `https://claude.ai/api/mcp/auth_callback`. Yenileme token'ı bekler.
  - Claude Code `http://localhost:<port>/callback` kullanır.
  - ChatGPT'nin dönüş adresi `https://chatgpt.com/connector_platform_oauth_redirect`; API anahtarıyla bağlanmayı
    desteklemez.

Mevcut sistemde durumsuz JWT vardı (web girişi, ADR-006); `/mcp` yalnızca `Authorization: Bearer` kabul ediyordu.
Bu yalnızca token'ı elle yapıştırmayı (Claude'da istek başlığı) mümkün kılıyor; ChatGPT ile çalışmıyor ve token
8 saatte doluyor.

## Kararlar

### Yetkilendirme sunucusu

1. **Spring Authorization Server, aynı `server` uygulamasında.** Spring Security 7.1.3'ün parçasıdır; Boot
   starter'ı `spring-boot-starter-security-oauth2-authorization-server`, sürümü Boot yönetir. Ayrı bir servis
   kurulmadı: kullanıcılar, şifreler ve imza anahtarı zaten burada. Topluluk kütüphanesi `mcp-security`
   kullanılmadı: kullanılan MCP SDK sürümüyle (2.1.0) uyumu doğrulanamadı. Gereken özelleştirmeler küçük ve
   aşağıda listeli.
2. **Filtre zincirleri.** Mevcut durumsuz API zincirinden önce iki durumlu (HTTP oturumlu) zincir gelir:
   - yetkilendirme sunucusu uç noktaları: `/.well-known/oauth-authorization-server`, `/oauth2/register`,
     `/oauth2/authorize`, `/oauth2/token`, `/oauth2/jwks`, `/oauth2/revoke`, `/oauth2/introspect`;
   - Türkçe giriş ve izin sayfaları: `/oauth2/login`, `/oauth2/consent`.

   Oturum yalnızca tarayıcıdaki yetkilendirme adımlarında kullanılır. `/api/**` ve `/mcp` durumsuz kalır.
3. **Açık dinamik kayıt (DCR).** Kayıt hiçbir yetki vermez: yetki, kullanıcının girişi ve izin ekranıyla gelir.
   İstekteki değerler yok sayılır ve her istemci aynı sabit ayarlarla kaydedilir; yanıt gerçek değerleri döner
   (RFC 7591 3.2.1). Sabit ayarlar:
   - yalnızca `authorization_code` ve `refresh_token`;
   - PKCE ve izin ekranı zorunlu;
   - tek kapsam `mcp`;
   - kimlik doğrulama `none`, `client_secret_basic` ya da `client_secret_post`. Gizli anahtar BCrypt ile saklanır.

   **Kabul edilen dönüş adresleri:**
   - `https`;
   - `http` yalnızca bu makine için (`localhost`, `127.x.x.x`, `[::1]`);
   - masaüstü uygulama şemaları (RFC 8252 7.1).

   `javascript:`, `data:`, `file:` ve parça (`#`) içeren adresler reddedilir.

   CIMD desteklenmiyor: Spring Authorization Server'da yok.
4. **Giriş ve izin.**
   - Giriş sayfası web arayüzüyle aynı kullanıcıları ve şifreleri kullanır. Hatalı kullanıcı adı, hatalı şifre ve
     pasif kullanıcı aynı hatayı verir. Form CSRF korumalıdır.
   - İzin ekranı her istemci için bir kez gösterilir. Uygulama adını, hesabı (ad ve rol), uygulamanın neler
     yapabileceğini ve yönlendirilecek adresi gösterir.
   - "Reddet" istemciye `access_denied` döner.
   - Sayfalar sunucuda üretilen sade HTML'dir (şablon motoru yok). Her değer kaçışlanarak yazılır.
5. **Erişim token'ı.**
   - Web girişiyle aynı RSA anahtarıyla imzalı bir JWT'dir.
   - **Claim'ler:**
     - `iss`: sunucunun dış adresi;
     - `aud`: `<dış adres>/mcp`;
     - `sub`: kullanıcı adı;
     - `role` ve, yalnızca müşteride, `customerId`;
     - `client_id` (RFC 9068) ve `scope`.
   - Ömrü 1 saattir.
   - Kullanıcı her token üretiminde veritabanından okunur. Rolü değişen kullanıcının yeni token'ı yeni rolü taşır;
     pasif kullanıcı token yenileyemez.
   - Tool'lardaki `AccessGuard` kontrolü değişmeden çalışır. Bağlanan yapay zekâ, kullanıcının rolünden fazlasını
     yapamaz.
6. **Yenileme token'ı public istemcilere de verilir.**
   - Spring varsayılan olarak vermiyor; o durumda Claude bağlantısı saatte bir koparak yeniden giriş isterdi.
   - OAuth 2.1 (4.3.1), yenileme token'ı ya token'ı gönderene bağlı ya da tek kullanımlık olursa buna izin verir.
     Burada tek kullanımlık seçildi: her yenilemede yeni token verilir, eskisi geçersiz olur. Ömür 30 gündür.
   - Spring, public istemciyi token uç noktasında yalnızca PKCE'li kod değişiminde tanır. Bu yüzden
     `grant_type=refresh_token` + `client_id` isteğini tanıyan küçük bir sınıf eklendi
     (`PublicClientRefreshAuthentication`).
   - Bir yenileme token'ı başka bir istemci adına kullanılamaz.
7. **Kapsam ve `resource`.**
   - Tek kapsam `mcp`. Asıl yetki sınırı rol; kapsam ayrıca bir ayrım yapmaz.
   - Kapsam göndermeyen isteğe `mcp` varsayılır. MCP'de kapsam isteğe bağlıdır, Spring ise boş kapsamlı izni
     reddeder.
   - `resource` verilmişse bu sunucunun MCP adresi olmalıdır (sondaki `/` yok sayılır); değilse `invalid_target`
     hatası döner.
   - `aud` her zaman MCP kaynağıdır.
8. **Yönlendirme adresi doğrulaması.**
   - Spring, yalnızca IP biçimindeki loopback adreslerde portu yok sayar. `localhost` da loopback sayıldı: Claude
     Code'un portu oturuma göre değişebilir.
   - Diğer adresler tam eşleşmelidir. Kayıtlı olmayan adrese yönlendirme yapılmaz; hata sayfada kalır.
9. **Kalıcılık: JDBC** (`V6__oauth2_authorization_server.sql`, Spring'in şeması, PostgreSQL uyarlamasıyla).
   - İstemciler, yetkilendirmeler ve izinler sunucu yeniden başlayınca da durur.
   - `JWT_PRIVATE_KEY` `.env`'de tanımlı değilse yeniden başlatma erişim token'larını geçersiz kılar. İstemci
     yenileme token'ıyla yenisini alır.
10. **Dış adres: `DEPOPILOT_PUBLIC_URL`** (`depopilot.oauth.public-url`; yalnızca şema ve adres).
    - `iss`, metadata'daki uç noktalar, `aud` ve `resource_metadata` buradan türetilir, istekten türetilmez. Tünel
      veya ters vekil arkasında da token'lardaki adres sabit kalır.
    - `server.forward-headers-strategy: native` ile giriş sayfası yönlendirmeleri `https` dış adrese gider.
      `X-Forwarded-*` başlıkları yalnızca yerel ya da iç ağdaki vekilden kabul edilir.

### Kaynak sunucu (`/mcp`)

11. **Keşif.**
    - Korunan kaynak metadata'sı `/.well-known/oauth-protected-resource` ve `/.well-known/oauth-protected-resource/mcp`
      adreslerinde yayınlanır. İçeriği: `resource`, `authorization_servers`, `scopes_supported`.
    - 401 yanıtları `resource_metadata` parametresini taşır. Gövde, önceki gibi Türkçe ProblemDetail'dir.
12. **İki tür token, iki kural.** İkisi de aynı anahtarla imzalıdır:
    - **Web girişi** (`iss = depopilot`): REST ve MCP. Web arayüzü ve sitedeki asistan bunu kullanır; davranışı
      değişmedi.
    - **Harici istemci** (`iss = dış adres`): `aud` bu sunucunun MCP kaynağını, token `client_id`'yi içermek
      zorundadır. Başka kaynak için verilmiş token reddedilir (401). **Yalnızca `/mcp`:** REST'te rol yetkisi
      almaz, her REST isteğinde 403 döner.

      Gerekçe: "LLM onaylamaz". Onay ve red yalnızca REST'tedir; harici istemciye verilen token, müdürün token'ı
      olsa bile, onay uç noktasına ulaşamaz. `/api/auth/me` de artık bir rol ister.
13. **Hata açıklamaları.** OAuth protokol hatalarının açıklamaları (`error_description`, `WWW-Authenticate`)
    İngilizce ve ASCII'dir: RFC 6749 bu alanlarda ASCII dışı karaktere izin vermez, ayrıca bunlar kullanıcıya değil
    istemci uygulamaya gider. Kullanıcının gördüğü giriş ve izin sayfaları Türkçedir.

## Sonuçlar

**Sınanan:**

- `McpOAuthFlowTest`, gerçek HTTP üzerinden ve bir tarayıcı gibi (çerezler, yönlendirmeler, CSRF'li form):
  - keşif ve dinamik kayıt;
  - PKCE'li yetkilendirme, giriş, izin, token;
  - kullanıcının rolüyle MCP tool çağrısı ve REST'te 403;
  - yenileme token'ı rotasyonu: eski token reddedilir, başka istemci adına kullanılamaz;
  - müşterinin yalnızca kendi tool'ları;
  - gizli anahtarlı istemci;
  - iznin reddedilmesi ve yanlış şifre;
  - güvensiz dönüş adresi, başka `resource` ve PKCE'siz istek;
  - `localhost`'ta port serbestliği;
  - başka `aud` taşıyan token'ın reddi.

  Yetkilendirme sunucusunun dış adresi testte istek adresinden farklıdır.
- `RestAccessMatrixTest`: harici istemci token'ı her REST endpoint'inde ve her rolde 403 alır.
- Birim testleri: `McpClientRegistrationsTest`, `OAuthPropertiesTest`, `TokenIssuerValidatorTest`.

**Sınanmayan:** Gerçek Claude ya da ChatGPT ile canlı bağlantı bu ortamda denenmedi: dışarıdan erişilebilir HTTPS
adresi yok. Akış, istemcilerin belgelenmiş adımlarıyla birebir test edildi. İlk canlı denemede istemci tarafındaki
farklılıklar (ör. kayıt isteğindeki alanlar) ortaya çıkabilir.

**Sınırlar ve ileri çalışmalar:**

- **Erişim:** Claude ve ChatGPT bulut üzerinden 443 portuna HTTPS ile bağlanır, bu yüzden sunucunun internette
  olması gerekir. Yerel demo için bir tünel (ör. ngrok) kullanılır. Claude Code `localhost` ile çalışır.
  ChatGPT'de değiştirici tool'ların kullanılabilmesi abonelik planına bağlıdır.
- **Açık kayıt ve iptal:** Açık kayıt çok sayıda istemci kaydıyla kötüye kullanılabilir. Hız sınırı ve kullanılmayan
  kayıtların temizliği yok. Web arayüzünde "bağlı uygulamalar" ekranı yok; bağlantı istemciden kaldırılır ya da
  yenileme token'ının süresi dolunca biter.
- **Tool listesi ve audit:**
  - Tool listesi role göre süzülmüyor (spec 15). İzinsiz tool çağrısı Türkçe yetki hatası döner.
  - Audit kaydı, çağrının hangi istemciden geldiğini yazmıyor. Bilgi token'daki `client_id`'de mevcut.
- **Pasifleştirilen kullanıcı:** elindeki erişim token'ı en çok 1 saat daha geçerlidir; yenileme reddedilir.
