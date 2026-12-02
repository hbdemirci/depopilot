# DepoPilot

Depo ve lojistik operasyonları için **MCP (Model Context Protocol) sunucusu** ve Türkçe sohbet asistanı.

Bir e-ticaret firmasının bölge deposunda siparişlerin planlanması, raflardan toplanması ve araçlara yüklenmesi, MCP tool'ları olarak dışa açılır. Depo müdürü, sevkiyat sorumlusu, toplayıcı ve müşteri sistemle doğal dille konuşur:

- "Yarın teslim edilecek İzmir siparişlerini planla."
- "B-07 rafında ne var?"
- "SP-10423 numaralı siparişim nerede?"

> **LLM hesap yapmaz, karar vermez, onaylamaz.** Rota, yükleme ve toplama sırası deterministik algoritmalarla (OR-Tools ve heuristikler) hesaplanır. Değiştirici işlemler insan onayına düşer.

Ayrıntılı tasarım: [PROJE_SPEC.md](PROJE_SPEC.md) · Karar kayıtları: [docs/adr](docs/adr)

## Durum

Faz 4: domain modeli, okuma ağırlıklı REST API, deterministik demo verisi, sipariş simülatörü, MCP sunucusunun
okuma tool'ları ve optimizasyon motoru (OR-Tools sevkiyat planı, toplama rotası heuristikleri, benchmark) hazır.
Planlar bu fazda yalnızca öneri (PROPOSED) olarak kaydedilir; onay akışı Faz 6'da. Ayrıntılı kurulum ve mimari
diyagram Faz 10'da bu dosyaya eklenecek.

## MCP sunucusu

Streamable HTTP, `http://localhost:8080/mcp`. Kimlik doğrulama Faz 5'te gelene kadar yalnızca `local` profilinde
açıktır (ADR-004).

| Tür | Ad |
|---|---|
| Tool (okuma) | `get_daily_summary`, `find_product`, `list_low_stock`, `get_order_status`, `search_orders`, `list_vehicles`, `get_plan` |
| Tool (öneri) | `propose_shipment_plan(cities, deliveryDate, vehicleIds?)`: planı hesaplar ve PROPOSED kaydeder, durum değiştirmez |
| Resource | `depo://layout`, `depo://fleet` |
| Prompt | `daily_briefing`, `plan_city_deliveries(city, date)` |

```bash
./mvnw -pl server spring-boot:run -Dspring-boot.run.profiles=dev,local
npx -y @modelcontextprotocol/inspector --cli http://localhost:8080/mcp --transport http --method tools/list
```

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
curl -X POST localhost:8080/api/admin/demo/reset              # sabit seed'e dön
curl -X POST "localhost:8080/api/admin/clock/advance?minutes=120"  # simülasyon saatini ileri sar
curl -X POST "localhost:8080/api/admin/simulator/orders?count=5"   # elle sipariş üret
```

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
| `web` | 5173 | React arayüzü: sohbet + harita, onaylar, toplayıcı ekranı |
