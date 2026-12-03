# ADR-006: Kimlik doğrulama, yetkilendirme ve audit

- Durum: Kabul edildi
- Tarih: 2026-12-03
- İlgili: PROJE_SPEC Bölüm 9 (9.3 hariç; o Faz 7), 6.1, 12 (Faz 5)

## Bağlam

Faz 3'te MCP uç noktası kimlik doğrulamasızdı ve yalnızca `local` profilinde açılıyordu; REST herkese açıktı.
Spec; JWT ile giriş, `/api/**` ve `/mcp` için OAuth2 Resource Server, token'sız MCP isteğine 401, her tool'da açık
rol kontrolü, müşteriye satır bazlı kısıt ve her MCP çağrısının audit kaydını istiyor. assistant (Faz 7) kullanıcının
token'ını MCP'ye aynen iletecek; bu yüzden token'ı başka bir servisin de doğrulayabilmesi gerekiyor.

## Kararlar

### Token

1. **RS256 + JWKS** (spec'in tercih ettiği yol; HS256 ortak sır gerektirirdi). Sunucu token'ı hem üretir hem
   doğrular; doğrulama yerel açık anahtarla yapılır. Açık anahtar `GET /.well-known/jwks.json` ile yayınlanır
   (herkese açık, özel anahtar parçası içermez); assistant Faz 7'de buradan doğrulayacak.
2. **Anahtar yalnızca `.env`'de**: `JWT_PRIVATE_KEY`, PKCS#8 RSA (PEM ya da tek satır base64), en az 2048 bit.
   Anahtar kimliği (`kid`) RFC 7638 parmak izidir. Tanımlı değilse açılışta **geçici anahtar** üretilir ve uyarı
   loglanır; sunucu yeniden başlayınca token'lar geçersiz olur. Geliştirme ve demo için yeterli; Faz 10'da
   docker-compose `.env` ile kalıcı anahtar verecek. Anahtar içeriği hiçbir log, hata mesajı veya `toString`'e
   yazılmaz.
3. **Claim'ler:** `iss` (`depopilot`), `sub` (kullanıcı adı), `iat`, `exp`, `role`, yalnızca müşteride
   `customerId`. Ad, adres gibi kişisel veri yok; web arayüzü bunları `GET /api/auth/me`'den alır. Ömür 8 saat
   (bir vardiya, `depopilot.security.jwt.ttl`).
4. **Doğrulama:** yalnızca RS256 imzası (`alg: none` ve başka anahtar reddedilir), `iss`, `exp`/`nbf` (60 sn
   tolerans), boş olmayan `sub`, bilinen bir `role`. Hepsi testli.
5. **Token süreleri gerçek saatle** (`Clock.systemUTC()`), simülasyon saatiyle değil. "Zaman için daima
   `SimulationClock`" kuralının bilinçli istisnası: demo sırasında simülasyon saati ileri sarılabilir, token
   ömrü ise güvenlik içindir ve token'ı doğrulayan diğer servisler gerçek saati kullanır. Audit kaydının
   `created_at` alanı ise diğer iş kayıtları gibi simülasyon saatindendir (spec Bölüm 5).
6. **Durumsuz:** pasifleştirilen kullanıcının elindeki token süresi dolana kadar geçerli kalır. Kabul edilen sınır;
   iptal listesi ya da kısa ömür + yenileme token'ı ileri çalışma.

### Giriş

7. `POST /api/auth/login` `{username, password}` → `{accessToken, tokenType: "Bearer", expiresIn, expiresAt, user}`,
   `Cache-Control: no-store`. Bilinmeyen kullanıcı, yanlış şifre ve pasif kullanıcı **aynı** 401 mesajını alır;
   kullanıcı yoksa da sahte bir BCrypt karşılaştırması yapılır, yanıt süresinden kullanıcı adı tahmin edilemesin.
   Hız sınırlama (brute force) kapsam dışı; ileri çalışma.

### Yetkilendirme

8. **Filtre zinciri durumsuz:** session yok, CSRF kapalı (cookie yok, yalnızca `Authorization: Bearer`), form login
   ve HTTP Basic kapalı. 401 ve 403 yanıtları uygulamanın geri kalanı gibi Türkçe ProblemDetail; 401'de
   `WWW-Authenticate: Bearer` başlığı korunur (geçersiz token'da `error="invalid_token"`).
9. **REST yetkileri tek tabloda** (`SecurityConfig`), tabloda olmayan her istek `denyAll`. Yeni bir endpoint'i
   tabloya eklemeyi unutmak onu açmaz, kapatır. `RestAccessMatrixTest`, uygulamada kayıtlı her `/api` endpoint'inin
   matriste olduğunu da doğrular.

   | Endpoint | Roller |
   |---|---|
   | `POST /api/auth/login`, `GET /.well-known/jwks.json`, `GET /actuator/health` | herkese açık |
   | `GET /api/auth/me`, `/mcp` | giriş yapmış herkes |
   | `GET /api/products/**`, `/api/locations/**`, `/api/stock/**` | M, D, P |
   | `GET /api/stock/low`, `/api/orders`, `/api/customers/**`, `/api/vehicles/**`, `/api/plans/**`, `/api/summary/**` | M, D |
   | `GET /api/orders/{orderNo}` | M, D, C (müşteri yalnızca kendi siparişi) |
   | `GET /api/audit`, `/api/admin/**` | M |

10. **MCP:** `/mcp` yalnızca kimlik ister; rol kontrolü her tool'un başındaki açık `accessGuard.require(...)`
    çağrısıdır (method security proxy'si yok). `AccessGuard`, kullanıcıyı SecurityContext'teki doğrulanmış JWT'den
    okur. Servlet ortamında Spring AI MCP sunucusu `immediateExecution` ile tool'u istek thread'inde çalıştırdığı
    için bağlam doludur. Bunu `McpAccessMatrixTest` doğrular: 4 rol × 8 tool ve 2 resource, gerçek token'larla,
    sonuç role göre değişiyor. `local` profili kaldırıldı; MCP her profilde açık.
11. **Müşteri kısıtı:** `get_order_status` ve `GET /api/orders/{orderNo}` başkasının siparişi için "bulunamadı"
    döner; siparişin varlığı da sızdırılmaz.

### Audit

12. `audit_log` (V4): kullanıcı, rol, kanal (`MCP`/`REST`), işlem, maskelenmiş argümanlar (jsonb), başarı, hata
    mesajı, süre (ms), zaman. **Her MCP tool çağrısı ve resource okuması** `McpToolRunner`'da yazılır; yetki
    hatası dahil. Tool'lar argümanlarını `AuditArguments.of(...)` ile verir.
13. **Maskeleme:** anahtar adında `password`, `token`, `secret`, `authorization` geçen değerler `***`; metinler 200
    karakterde kesilir; boş değerler yazılmaz. Beklenmeyen hatada yalnızca genel mesaj ve exception sınıf adı
    yazılır (mesaj veri sızdırabilir).
14. **Kendi transaction'ında** (`REQUIRES_NEW`): işlem geri alınsa da denemenin izi kalır. Audit yazılamazsa işlem
    engellenmez, hata loglanır (fail-open). Tek kişilik demo sisteminde erişilebilirlik tercih edildi.
15. `GET /api/audit` (yalnızca müdür): en yeni önce, `username`, `channel`, `action`, `success` filtreleri.
16. Kapsam dışı kalanlar: giriş denemeleri audit'lenmiyor (spec istemiyor). MCP SDK'nın JSON şema doğrulamasına
    takılan çağrılar tool gövdesine hiç ulaşmadığı için audit'e düşmüyor, yalnızca SDK uyarı logu var. Onay ve red
    işlemleri Faz 6'da `AuditService.audited` ile `REST` kanalından yazılıyor (ADR-007 #7).

### Testler

17. Mevcut REST testleri `@WithJwtUser` ile doğrulanmış bir JWT bağlamında çalışır (imza atlanır). İmza, süre,
    issuer, rol, `alg: none`, yabancı anahtar ve 401/403 davranışı gerçek token'larla `AuthApiTest`,
    `RestAccessMatrixTest` (26 kural × 4 rol + token'sız) ve `McpAccessMatrixTest`'te test edilir.

## Sonuçlar

- MCP Inspector ve harici MCP istemcileri artık token ile bağlanır:
  `--header "Authorization: Bearer <token>"`.
- CORS tanımlı değil: web arayüzü (Faz 8) geliştirmede Vite proxy'si üzerinden aynı kökten konuşacak. HTTPS
  dağıtımın işi (Faz 10).
- Token aktarımı (9.3) Faz 7'de: assistant kendi yetkili hesabı olmadan kullanıcının token'ını iletecek.
