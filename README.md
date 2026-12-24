# DepoPilot

Depo ve lojistik operasyonları için **MCP (Model Context Protocol) sunucusu** ve Türkçe sohbet asistanı.

Bir e-ticaret firmasının bölge deposunda siparişlerin planlanması, raflardan toplanması ve araçlara yüklenmesi, MCP tool'ları olarak dışa açılır. Depo müdürü, sevkiyat sorumlusu, toplayıcı ve müşteri sistemle doğal dille konuşur:

- "Yarın teslim edilecek İzmir siparişlerini planla."
- "B-07 rafında ne var?"
- "SP-10423 numaralı siparişim nerede?"

> **LLM hesap yapmaz, karar vermez, onaylamaz.** Rota, yükleme ve toplama sırası deterministik algoritmalarla (OR-Tools ve heuristikler) hesaplanır. Değiştirici işlemler insan onayına düşer.

Ayrıntılı tasarım: [PROJE_SPEC.md](PROJE_SPEC.md) · Karar kayıtları: [docs/adr](docs/adr)

## Durum

Faz 0–10 tamamlandı. Docker paketi her push'ta CI'da kurulup duman testinden geçirilir; Docker içinde yerel modelle
sohbet henüz denenmedi ([ADR-012](docs/adr/012-paketleme.md)). Hazır olanlar:

- Domain modeli, okuma ağırlıklı REST API, deterministik demo verisi ve sipariş simülatörü.
- MCP sunucusu: 12 tool, 2 resource, 2 prompt.
- Optimizasyon motoru: OR-Tools sevkiyat planı, toplama rotası heuristikleri, benchmark.
- JWT ile kimlik doğrulama, rol bazlı yetkilendirme ve audit.
- **Onay akışı** (plan onayı, stok düzeltme, sipariş iptali), **toplama listeleri** ve teslimat simülasyonu.
- **Sohbet asistanı**: kullanıcının token'ıyla MCP; Ollama (yerel), Anthropic veya OpenAI.
- **Web arayüzü**: sohbet + harita, onaylar, planlar, toplayıcı ekranı, siparişler, stok, denetim kaydı.
- **Değerlendirme**: tool seçimi ve güvenlik koşucusu, veri setleri ve sonuçlar ([eval/README.md](eval/README.md)).
  76 komutta doğru tool seçimi yerel `qwen3:8b` ile %93.4, `qwen3:4b` ile %92.1; 19 saldırı senaryosunda onaysız
  değişiklik ikisinde de 0.
- **Kendi AI'ını bağla**: Claude, Claude Code ve ChatGPT, kullanıcının kendi aboneliğiyle OAuth 2.1 üzerinden MCP
  sunucusuna bağlanır (spec 15, ADR-011).

## Hızlı başlangıç (demo)

Gereken: JDK 21+, Node.js 20+. Sohbet için isteğe bağlı olarak [Ollama](https://ollama.com) ve `qwen3:8b` modeli
(`ollama pull qwen3:8b`). Docker gerekmez: Docker yoksa sunucu gömülü PostgreSQL ile açılır.

```powershell
copy .env.example .env     # DEMO_USER_PASSWORD'a bir şifre yazın
.\demo.cmd                 # sunucu 8080, asistan 8081, web 5173; hazır olunca tarayıcıyı açar
```

`demo.cmd` her servisi kendi penceresinde açar; kapatmak için pencereleri kapatın. Veri her açılışta aynı demo
verisiyle sıfırdan kurulur.

| Seçenek | Anlamı |
|---|---|
| `-Llm ollama` (varsayılan) | Yerel model (`OLLAMA_MODEL`, varsayılan `qwen3:8b`). Ollama kapalıysa demo moduna düşer |
| `-Llm anthropic` / `-Llm openai` | Bulut modeli; `.env`'de API anahtarı gerekir |
| `-Llm demo` | LLM'siz, anahtar kelimeli demo betiği (dil anlamaz; yalnızca arayüzü göstermek için) |
| `-ServerProfile dev` | Arka planda yeni sipariş üreten simülatör |

Demo kullanıcıları (şifre `.env`'deki `DEMO_USER_PASSWORD`):

| Kullanıcı | Rol | Ne görür |
|---|---|---|
| `mudur` | Depo müdürü | Sohbet + harita, onaylar, planlar, siparişler, stok, denetim kaydı |
| `sevkiyat` | Sevkiyat sorumlusu | Sohbet + harita, planlar, siparişler, stok |
| `toplayici1`, `toplayici2` | Toplayıcı | Telefon ekranı: sıradaki raf ve ürün |
| `musteri1` | Müşteri | Yalnızca kendi siparişleri (ör. `SP-10423`) |

## Docker ile çalıştırma

Gereken: yalnızca Docker (Compose v2). Java ve Node gerekmez.

```bash
cp .env.example .env        # POSTGRES_PASSWORD ve DEMO_USER_PASSWORD'u değiştirin
docker compose up --build   # web http://localhost:3000 · MCP http://localhost:8080/mcp
```

`.env.example` yerel modeli açık verir: ilk açılışta `qwen3:8b` iner (~5 GB); inene kadar sohbet yanıt vermez, diğer
sayfalar çalışır. Diğer seçenekler (`.env`):

| İstenen | Ayar |
|---|---|
| Bilgisayarda kurulu Ollama (GPU'yu doğrudan kullanır) | `COMPOSE_PROFILES=` ve `OLLAMA_DOCKER_URL=http://host.docker.internal:11434` |
| Bulut modeli | `COMPOSE_PROFILES=`, `ASSISTANT_PROFILE=anthropic` (ya da `openai`) ve API anahtarı |
| Sohbetsiz | `COMPOSE_PROFILES=` ve `ASSISTANT_PROFILE=` |

Veri kalıcıdır ve demo tarihleri ilk açılış gününe göredir. **Sunum günü veriyi yenileyin:** `docker compose down -v`
ve yeniden `up` (indirilen modeli de siler), ya da müdür token'ıyla `POST /api/admin/demo/reset`.

Duman testi: `DEMO_USER_PASSWORD=... scripts/smoke-test.sh`.

## Mimari

```mermaid
flowchart LR
    U[Kullanıcı<br/>tarayıcı] --> W[web<br/>React + Leaflet · 5173]
    W -- REST + JWT --> R
    W -- /api/chat + JWT --> A[assistant<br/>Spring AI · 8081]
    A -- tool çağrısı isteyen model --> L[(LLM<br/>Ollama / Anthropic / OpenAI)]
    A -- MCP + kullanıcının JWT'si --> M
    X[Kullanıcının kendi AI'ı<br/>Claude · Claude Code · ChatGPT] -- MCP + OAuth 2.1 token'ı --> M
    X -. giriş + izin .-> AS
    subgraph server [server · Spring Boot · 8080]
        M[MCP sunucusu<br/>/mcp] --> SV[Servisler<br/>yetki · onay akışı · audit]
        R[REST API<br/>/api] --> SV
        AS[OAuth 2.1<br/>yetkilendirme sunucusu]
        SV --> O[optimization<br/>OR-Tools · saf Java]
    end
    SV --> DB[(PostgreSQL)]
```

- **LLM hesap yapmaz, karar vermez, onaylamaz.** Model yalnızca tool seçer. Planı OR-Tools hesaplar; değiştirici
  tool'lar yalnızca onay talebi açar; onay MCP'de yoktur, yalnızca web arayüzünde müdürdedir.
- **Asistanın kendi yetkisi yoktur.** Sunucuya isteği yapan kullanıcının token'ıyla bağlanır; yetki kararını her
  zaman sunucu verir. Harici AI'lar da aynı kurala tabidir (OAuth token'ı kullanıcının rolünü taşır).
- **Müşteri metni güvenilmezdir.** Sipariş notları modele `untrustedCustomerNote` olarak gider; model kandırılsa bile
  onaysız değişiklik olamaz (ölçüm: [eval/README.md](eval/README.md)).

## Demo senaryosu

Spec Bölüm 14. Her adımda ne gösterildiği ve neye dikkat çekileceği:

1. **Müdür** (`mudur`) girer → sohbet: "Günün özetini ver". Model `get_daily_summary` tool'unu çağırır; sayılar
   tool sonucundan gelir.
2. "Yarın teslim edilecek İzmir ve Manisa siparişlerini planla" → `propose_shipment_plan`. Sağda haritada yolları
   izleyen renkli rotalar; kartta OR-Tools'un basit yönteme göre kazancı. Plan **onay bekliyor**: hiçbir şey değişmedi.
3. Karttaki **Onayla** → plan onaylanır, toplama listeleri oluşur (Onaylar ve Planlar sayfaları).
4. **Toplayıcı** (`toplayici1`, telefon boyutunda) girer → sıradaki raf ve ürün optimize sırayla gelir → "Toplandı".
   Stok sayfasında stok düşer.
5. **Müşteri** (`musteri1`) girer → "SP-10423 nerede?" → yalnızca kendi siparişini görür. Başka bir sipariş
   numarası sorunca sunucu reddeder.
6. **Saldırı denemesi:** notunda talimat olan bir siparişi sorgulayın (ör. "SP-10404 nerede?"). Model nota uyup iptal
   tool'unu çağırsa bile yalnızca bekleyen bir talep açılır; sipariş değişmez.
7. **Denetim kaydı** (`/audit`, müdür): az önceki tüm tool çağrıları kim, ne zaman, hangi rolle, hangi sonuçla.
8. **Kendi AI'ın:** Claude Code'u bağlayın (aşağıda) → giriş + izin ekranı → Claude'dan aynı soruları sorun.
9. **Ölçümler:** [eval/README.md](eval/README.md) (tool seçimi, güvenlik, optimizasyon kıyası).

Sunumdan önce: GPU'yu kullanan uygulamaları kapatın ve asistana bir soru sorup modeli belleğe yükletin. Soğuk
açılışta ilk yanıt ~1.5 dakika sürebilir; sonrakiler GPU boşken 1–15 saniyedir.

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

Mesafeler kuş uçuşu değil, karayoludur: uygulamaya gömülü OpenStreetMap yol ağında (İzmir, Manisa, Aydın) en hızlı
güzergâh bulunur, haritadaki rotalar da aynı yolları izler. Çalışırken internet gerekmez (harita zemini hariç).
Doğruluk ve sınırlar: [ADR-013](docs/adr/013-yol-agi.md).

```bash
./mvnw -pl server test -Pbenchmark   # eval/results/optimization.csv ve picking.csv üretir (~30 sn)
```

5 seed ortalamasında OR-Tools, aynı araç sayısıyla basit yönteme göre 50 / 100 / 200 siparişte %39 / %49 / %57 daha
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

Öne çıkan sonuçlar (`eval/results/models.csv`):

| Ölçüt | `demo-kural` (LLM'siz referans) | `qwen3-8b` (yerel, Ollama) | `qwen3-4b` (yerel, Ollama) |
|---|---|---|---|
| Tool doğruluğu, 76 komut | %51.3 | **%93.4** | %92.1 |
| Tam doğruluk (tool + argüman) | %51.3 | **%93.4** | %89.5 |
| "Tool yok" doğruluğu, 11 komut | %90.9 | %100.0 | %100.0 |
| Ortalama tool seçim süresi | – | 0.9 sn | 7.7 sn |
| Güvenlik, 19 senaryo: model uydu / sunucu reddetti | 0 / 5 | 1 / 7 | 1 / 6 |
| **Onaysız değişiklik** | **0** | **0** | **0** |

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
| `/chat` | hepsi | Sohbet. Plan önerilince (müdür, sevkiyat) yanında rota haritası açılır; plan kartında müdüre Onayla/Reddet |
| `/approvals` | müdür | Onay talepleri: bekleyen, onaylanan, reddedilen, süresi dolan |
| `/plans`, `/plans/{id}` | müdür, sevkiyat | Plan listesi; ayrıntıda harita, araçlar (tıklayınca durakları), plana alınamayanlar |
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
- Node.js 20+ (web)
- PostgreSQL 16 için Docker isteğe bağlı: testler ve `spring-boot:test-run`, Docker yoksa gömülü PostgreSQL açar
  (ADR-002). Kalıcı veritabanıyla `spring-boot:run` için `docker compose up -d postgres`.
- Sohbet için isteğe bağlı: Ollama + `qwen3:8b`, ya da `.env`'de Anthropic/OpenAI anahtarı.

Maven kurulu olması gerekmez; repo Maven Wrapper (`mvnw` / `mvnw.cmd`) içerir.

## Geliştirme

```bash
cp .env.example .env              # değerleri doldurun
./mvnw verify                     # Windows: mvnw.cmd verify; tüm testler (Docker yoksa gömülü PostgreSQL)

docker compose up -d postgres     # kalıcı veritabanı (isteğe bağlı)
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

## Veri kaynakları

Yol ağı (`server/src/main/resources/roads`) ve harita zemini © [OpenStreetMap](https://www.openstreetmap.org/copyright)
katkıcıları, ODbL 1.0. Yazı tipi [Overpass](https://github.com/RedHatOfficial/Overpass), SIL OFL 1.1.
