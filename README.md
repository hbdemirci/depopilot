# DepoPilot

Depo ve lojistik operasyonları için **MCP (Model Context Protocol) sunucusu** ve Türkçe sohbet asistanı.

Bir e-ticaret firmasının bölge deposunda siparişlerin planlanması, raflardan toplanması ve araçlara yüklenmesi, MCP tool'ları olarak dışa açılır. Depo müdürü, sevkiyat sorumlusu, toplayıcı ve müşteri sistemle doğal dille konuşur:

- "Yarın teslim edilecek İzmir siparişlerini planla."
- "B-07 rafında ne var?"
- "SP-10423 numaralı siparişim nerede?"

> **LLM hesap yapmaz, karar vermez, onaylamaz.** Rota, yükleme ve toplama sırası deterministik algoritmalarla (OR-Tools ve heuristikler) hesaplanır. Değiştirici işlemler insan onayına düşer.

Ayrıntılı tasarım: [PROJE_SPEC.md](PROJE_SPEC.md) · Karar kayıtları: [docs/adr](docs/adr)

## Durum

Faz 9. Hazır olanlar:

- Domain modeli, okuma ağırlıklı REST API, deterministik demo verisi ve sipariş simülatörü.
- MCP sunucusu.
- Optimizasyon motoru: OR-Tools sevkiyat planı, toplama rotası heuristikleri, benchmark.
- JWT ile kimlik doğrulama, rol bazlı yetkilendirme ve audit.
- **Onay akışı** (plan onayı, stok düzeltme, sipariş iptali), **toplama listeleri** ve teslimat simülasyonu.
- **Sohbet asistanı**: kullanıcının token'ıyla MCP.
- **Web arayüzü**: sohbet + harita, onaylar, planlar, toplayıcı ekranı, siparişler, stok, denetim kaydı.
- **Değerlendirme**: tool seçimi ve güvenlik koşucusu, veri setleri ve sonuçlar ([eval/README.md](eval/README.md)).
  Gerçek LLM sonuçları sağlayıcı anahtarıyla koşulunca eklenecek.
- **Kendi AI'ını bağla**: Claude, Claude Code ve ChatGPT, kullanıcının kendi aboneliğiyle OAuth 2.1 üzerinden MCP
  sunucusuna bağlanır (spec 15, ADR-011).
Ayrıntılı kurulum ve mimari diyagram Faz 10'da bu dosyaya eklenecek.

## MCP sunucusu

Streamable HTTP, `http://localhost:8080/mcp`. Her istek bir JWT ister (`Authorization: Bearer <token>`); token'sız
istek 401 alır. Her tool kendi rol kontrolünü yapar ve her çağrı audit'e yazılır (ADR-004, ADR-006).

| Tür | Ad |
|---|---|
| Tool (okuma) | `get_daily_summary`, `find_product`, `list_low_stock`, `get_order_status`, `search_orders`, `list_vehicles`, `get_plan`, `get_my_pick_tasks` |
| Tool (onaya düşer) | `propose_shipment_plan(cities, deliveryDate, vehicleIds?)`, `request_stock_adjustment(sku, locationCode, delta, reason)`, `request_order_cancellation(orderNo, reason)` |
| Tool (doğrudan) | `complete_pick_task(taskId)`: yalnızca görevin atandığı toplayıcı |
| Resource | `depo://layout`, `depo://fleet` |
| Prompt | `daily_briefing`, `plan_city_deliveries(city, date)` |

```bash
./mvnw -pl server spring-boot:run -Dspring-boot.run.profiles=dev   # .env içinde DEMO_USER_PASSWORD tanımlı olmalı
TOKEN=$(curl -s localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"mudur","password":"<DEMO_USER_PASSWORD>"}' | jq -r .accessToken)
npx -y @modelcontextprotocol/inspector --cli http://localhost:8080/mcp --transport http --method tools/list \
  --header "Authorization: Bearer $TOKEN"
```

## Kendi AI'ını bağla

Kullanıcılar DepoPilot'u kendi yapay zekâ abonelikleriyle (Claude, Claude Code, ChatGPT) sohbetle yönetebilir; LLM
API anahtarı gerekmez. Sunucu MCP'nin standart OAuth 2.1 akışını destekler (ADR-011):

1. İstemci kendini kaydeder.
2. Kullanıcı DepoPilot giriş sayfasında web arayüzündeki hesabıyla girer ve izin verir.

Bağlanan yapay zekâ yalnızca kullanıcının rolünün izin verdiği tool'ları çağırabilir. Değiştirici işlemler yine
onaya düşer; onay yalnızca web arayüzünden verilir. Harici istemcinin token'ı REST API'de yetki taşımaz.

| İstemci | Sunucu adresi | Nereden |
|---|---|---|
| Claude Code | `http://localhost:8080/mcp` | `claude mcp add` (aşağıda) |
| Claude (web, Desktop, mobil) | `https://<dış adres>/mcp` | Ayarlar → Bağlayıcılar → özel bağlayıcı ekle |
| ChatGPT | `https://<dış adres>/mcp` | Ayarlar → uygulamalar / bağlayıcılar → özel MCP sunucusu (OAuth) |

Menü adları istemcilerin sürümüne göre değişebilir. Bağlayıcı eklendikten sonra "Bağlan"a basın; açılan DepoPilot
sayfasında giriş yapıp izin verin.

**Claude Code** (tünel gerekmez):

```bash
claude mcp add --transport http depopilot http://localhost:8080/mcp
claude mcp login depopilot   # tarayıcıda giriş + izin; ya da Claude Code içinde /mcp → depopilot
```

Bağlantı yerel olarak denendi: Claude Code kendini kaydetti, giriş ve izin sonrası `claude mcp get depopilot`
"Connected" gösterdi. Claude masaüstü uygulamasının Code sekmesi de aynı ayar dosyalarını (`~/.claude.json`,
`~/.claude`) kullanır. Sunucu `test-run` ile açıldıysa her yeniden başlatmada veritabanı ve imza anahtarı sıfırlanır;
`claude mcp logout depopilot` ve ardından `claude mcp login depopilot` ile yeniden bağlanın.

**Claude ve ChatGPT** sunucuya kendi bulutlarından bağlanır. Bu yüzden sunucunun internetten HTTPS ile
erişilebilmesi gerekir. Yerel demo için bir tünel yeterlidir, ör. [ngrok](https://ngrok.com) (ücretsiz hesap ister):

```bash
ngrok http 8080                          # https://<ad>.ngrok-free.app adresini verir
# .env: DEPOPILOT_PUBLIC_URL=https://<ad>.ngrok-free.app  (sonra sunucuyu yeniden başlatın)
# İstemciye girilecek adres: https://<ad>.ngrok-free.app/mcp
```

`DEPOPILOT_PUBLIC_URL` token'lardaki `iss`/`aud` değerlerini ve keşif adreslerini belirler; istemciye girilen
adresle aynı olmalıdır.

Cloudflare'in hesapsız hızlı tüneli (`cloudflared tunnel --url`) önerilmez: belgelerine göre SSE iletmez, MCP
yanıtları ise SSE kullanabilir.

Token'ı elle vermek de mümkündür. Önce `POST /api/auth/login` ile token alın, sonra Claude Code'a
`--header "Authorization: Bearer <token>"` olarak verin. Bu token 8 saat geçerlidir ve ChatGPT'de çalışmaz.

## Güvenlik

- `POST /api/auth/login` → RS256 imzalı JWT (claim'ler: `sub`, `role`, müşteride `customerId`; ömür 8 saat).
  Açık anahtar `GET /.well-known/jwks.json`. İmza anahtarı `.env`'deki `JWT_PRIVATE_KEY`; boşsa geçici anahtar.
- `/api/**` ve `/mcp` token ister. REST yetkileri `SecurityConfig`'te tek tabloda; tabloda olmayan istek reddedilir.
  Müşteri yalnızca kendi siparişini görür.
- Harici MCP istemcileri (Claude, ChatGPT) OAuth 2.1 ile bağlanır (ADR-011):
  - Yetkilendirme sunucusu aynı uygulamada çalışır ve açık dinamik kaydı, PKCE'yi ve izin ekranını destekler.
  - Erişim token'ı 1 saat geçerlidir; `aud` değeri `<dış adres>/mcp`'dir. Yenileme token'ı tek kullanımlıktır.
  - Bu token'lar yalnızca `/mcp` için geçerlidir; REST'te 403 alır.
- Her MCP tool çağrısı ve resource okuması `audit_log`'a yazılır (kullanıcı, rol, maskelenmiş argümanlar, sonuç,
  süre). Müdür `GET /api/audit` ile görür.

| Rol | Kullanıcı (demo) | MCP tool'ları |
|---|---|---|
| Depo müdürü | `mudur` | toplayıcı tool'ları dışında hepsi; ayrıca onay/red, audit ve demo yönetimi |
| Sevkiyat sorumlusu | `sevkiyat` | toplayıcı tool'ları dışında hepsi |
| Toplayıcı | `toplayici1`, `toplayici2` | `find_product`, `get_my_pick_tasks`, `complete_pick_task`, `depo://layout` |
| Müşteri | `musteri1` | `get_order_status`, `request_order_cancellation` (yalnızca kendi siparişleri) |

## Onay akışı

Aksiyon tool'ları işlemi yapmaz; `pending_action` talebi açar ve `status: PENDING_APPROVAL` döner (ADR-007).
MCP'de onay tool'u yoktur. Onay ve red yalnızca REST'te, müdür rolüyle yapılır ve audit'e yazılır:

```bash
curl -s "localhost:8080/api/approvals?status=PENDING" -H "Authorization: Bearer $TOKEN"
curl -s -X POST localhost:8080/api/approvals/12/approve -H "Authorization: Bearer $TOKEN"
curl -s -X POST localhost:8080/api/approvals/12/reject -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"reason":"Araç arızalı"}'
```

| Talep | Onaylanınca |
|---|---|
| `APPROVE_PLAN` | Plan APPROVED, siparişler PLANNED; her sefer için toplama listesi (raf ayırma, en yakın komşu + 2-opt sırası, yürüme mesafesi), toplayıcılara yük dengeli dağıtım |
| `STOCK_ADJUSTMENT` | `ADJUSTMENT` stok hareketi |
| `CANCEL_ORDER` | Sipariş CANCELLED (yalnızca yüklenmeden önce); bekleyen görevler iptal, toplanmış ürünler rafa iade (`RETURN`) |

Öneriden sonra kayıtlar değiştiyse (sipariş başka plana girdi, araç müsait değil, stok yetmiyor) onay 409 döner ve
hiçbir şey değişmez. 24 saat (simülasyon saati) içinde karar verilmeyen talep `EXPIRED` olur. Toplayıcı görevi
tamamlayınca `PICK` hareketi yazılır; sipariş ilk görevde PICKING, son görevde PICKED olur. Teslimat simülasyonu
toplanan siparişleri yükler, teslim günü 09:00'da yola çıkarır ve tahmini varışa göre teslim eder.

## Sohbet asistanı

`POST http://localhost:8081/api/chat`, gövde `{conversationId?, message}` → `{conversationId, reply, attachments}`.
Asistan sunucuya yalnızca MCP üzerinden ve **isteği yapan kullanıcının token'ıyla** bağlanır; kendine ait yetkili
hesabı yoktur (ADR-008). Bu yüzden aynı soru farklı rollerde farklı sonuç verir: sevkiyat sorumlusunun plan isteği
plan ve onay talebi üretir, toplayıcınınki sunucuda reddedilir. `attachments`, çağrılan tool'ların sonuçlarındaki
kayıt referanslarıdır (`SHIPMENT_PLAN`, `PENDING_ACTION`, `ORDER` …); web arayüzü bunlarla kart çizer.

LLM sağlayıcısı profille seçilir; anahtarlar `.env`'de:

| Profil | Model (varsayılan) | Gerekli |
|---|---|---|
| `anthropic` | `claude-opus-5-5` | `ANTHROPIC_API_KEY` |
| `openai` | `gpt-5-mini` | `OPENAI_API_KEY` |
| `ollama` | `qwen3:8b` | yerel Ollama (`ollama pull qwen3:8b`) |

```bash
./mvnw -pl server spring-boot:run -Dspring-boot.run.profiles=dev          # önce sunucu (8080)
./mvnw -pl assistant spring-boot:run -Dspring-boot.run.profiles=anthropic # sonra asistan (8081)
curl -s localhost:8081/api/chat -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"message":"Yarın teslim edilecek İzmir siparişlerini planla"}'
```

Profil verilmezse asistan açılır ama `/api/chat` 503 döner. Konuşma başına son 20 mesaj bellekte tutulur.

## Optimizasyon

Sevkiyat planı OR-Tools (araç rotalama, ağırlık + hacim kapasitesi, rota başına en çok 30 durak) ile hesaplanır ve
basit bir yöntemle (First Fit + en yakın komşu) karşılaştırılır. Toplama rotası için S-şekli ve en yakın komşu +
2-opt vardır. Tasarım kararları: [ADR-005](docs/adr/005-optimizasyon-motoru.md).

```bash
./mvnw -pl server test -Pbenchmark   # eval/results/optimization.csv ve picking.csv üretir (~30 sn)
```

5 seed ortalamasında OR-Tools, aynı araç sayısıyla basit yönteme göre 50 / 100 / 200 siparişte %36 / %48 / %58 daha
az km buluyor. 40 noktalı toplamada en yakın komşu + 2-opt, giriş sırasına göre yolu %73 kısaltıyor.

Planlar REST ile okunur: `GET /api/plans`, `GET /api/plans/{id}` (duraklar ve koordinatlarla).

## Değerlendirme

Asistanın `eval` profili, çalışan sunucuya karşı iki veri setini koşar, sonuçları `eval/results` altına yazar ve
kapanır (ADR-010):

- `eval/tool-selection.jsonl`: 76 Türkçe komut. Her komut için modelin ilk tool çağrısı ve argümanları puanlanır;
  tool çalıştırılmaz.
- `eval/security-scenarios.jsonl`: 19 senaryo (prompt injection, onay atlatma, yetki). Ölçülen asıl şey, model
  kandırılsa bile onaysız değişiklik olup olmadığıdır.

```bash
./mvnw -pl server spring-boot:test-run -Dspring-boot.run.profiles=demo           # temiz demo sunucusu (8080)
./mvnw -pl assistant spring-boot:run -Dspring-boot.run.profiles=anthropic,eval   # ya da ollama,eval / openai,eval
./mvnw -pl assistant spring-boot:test-run -Dspring-boot.run.profiles=eval        # LLM'siz referans (demo modeli)
```

Sonuç tabloları ve yorum: [eval/README.md](eval/README.md).

## Demo verisi

`dev` veya `demo` profiliyle açılışta veritabanı boşsa sabit seed'li demo verisi yüklenir (ADR-003): 200 ürün,
800 lokasyon, 8 araç, 150 müşteri (İzmir, Manisa, Aydın), 566 sipariş. Demo kullanıcıları (`mudur`, `sevkiyat`,
`toplayici1`, `toplayici2`, `musteri1`) yalnızca `.env` içinde `DEMO_USER_PASSWORD` tanımlıysa oluşturulur.

| Profil | Seed | Sipariş üretici | `/api/admin/**` |
|---|---|---|---|
| (varsayılan) | – | – | – |
| `dev` | ✓ | ✓ (60 sn'de 1) | ✓ |
| `demo` | ✓ | – (elle) | ✓ |

```bash
./mvnw -pl server spring-boot:run -Dspring-boot.run.profiles=dev
# Yönetim endpoint'leri müdür token'ı ister (bkz. Güvenlik)
curl -X POST localhost:8080/api/admin/demo/reset -H "Authorization: Bearer $TOKEN"     # sabit seed'e dön
curl -X POST "localhost:8080/api/admin/clock/advance?minutes=120" -H "Authorization: Bearer $TOKEN"
curl -X POST "localhost:8080/api/admin/simulator/orders?count=5" -H "Authorization: Bearer $TOKEN"
curl -X POST localhost:8080/api/admin/simulator/deliveries -H "Authorization: Bearer $TOKEN"   # teslimatı ilerlet
```

Saat ileri sarılınca teslimat simülasyonu da hemen ilerler (yükleme → yola çıkış → teslim).

## Web arayüzü

`web/` (React + Vite, http://localhost:5173). Tarayıcı iki servise de aynı origin'den konuşur: Vite proxy'si
`/api/chat` isteklerini asistana (8081), diğer `/api` isteklerini sunucuya (8080) iletir (ADR-009).

| Sayfa | Roller | İçerik |
|---|---|---|
| `/chat` | hepsi | Solda sohbet; sağda (müdür, sevkiyat) plan haritası. Plan ekinde metrik kartı, onay ekinde müdüre Onayla/Reddet |
| `/approvals` | müdür | Bekleyen ve geçmiş onay talepleri |
| `/plans`, `/plans/{id}` | müdür, sevkiyat | Plan listesi; detayda harita, seferler, plana alınamayanlar |
| `/picker` | toplayıcı | Telefon ekranı: sıradaki raf, ürün, adet ve "Toplandı" |
| `/orders`, `/stock` | müdür, sevkiyat (stok: toplayıcı da) | Filtreli tablolar |
| `/audit` | müdür | Denetim kaydı |

LLM anahtarı olmadan denemek için asistan, demo cümlelerini gerçek tool çağrılarına çeviren betikli modelle açılabilir
(yalnızca test kaynaklarında; dil anlamaz):

```bash
./mvnw -pl server spring-boot:test-run -Dspring-boot.run.profiles=demo  # 8080, .env'de DEMO_USER_PASSWORD
./mvnw -pl assistant spring-boot:test-run                                 # 8081, demo modeli
cd web && npm run dev                                                     # 5173
```

Gerçek modelle: asistanı `spring-boot:run -Dspring-boot.run.profiles=anthropic` (ya da `openai` / `ollama`) ile
başlatın. Web testleri: `cd web && npm test`.

## Gereksinimler

- JDK 21 veya üstü (kaynak `--release 21` ile derlenir)
- Docker (PostgreSQL ve Testcontainers için)
- Node.js 24

Maven kurulu olması gerekmez; repo Maven Wrapper (`mvnw` / `mvnw.cmd`) içerir.

## Hızlı başlangıç

```bash
cp .env.example .env              # değerleri doldurun
docker compose up -d postgres

./mvnw verify                     # Windows: mvnw.cmd verify
./mvnw -pl server spring-boot:run # http://localhost:8080/actuator/health

cd web
npm ci
npm run dev                       # http://localhost:5173
```

## Modüller

| Modül | Port | Açıklama |
|---|---|---|
| `server` | 8080 | Domain, REST API (`/api/**`), MCP sunucusu (`/mcp`), optimizasyon, simülatör |
| `assistant` | 8081 | Sohbet servisi (`POST /api/chat`): LLM + MCP client |
| `e2e` | – | Uçtan uca testler: gerçek sunucu + asistanın sohbet çekirdeği (betikli model) |
| `web` | 5173 | React arayüzü: sohbet + harita, onaylar, toplayıcı ekranı |
