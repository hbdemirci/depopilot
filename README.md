# DepoPilot

Depo ve lojistik operasyonları için **MCP (Model Context Protocol) sunucusu** ve Türkçe sohbet asistanı.

Bir e-ticaret firmasının bölge deposunda siparişlerin planlanması, raflardan toplanması ve araçlara yüklenmesi, MCP tool'ları olarak dışa açılır. Depo müdürü, sevkiyat sorumlusu, toplayıcı ve müşteri sistemle doğal dille konuşur:

- "Yarın teslim edilecek İzmir siparişlerini planla."
- "B-07 rafında ne var?"
- "SP-10423 numaralı siparişim nerede?"

> **LLM hesap yapmaz, karar vermez, onaylamaz.** Rota, yükleme ve toplama sırası deterministik algoritmalarla (OR-Tools ve heuristikler) hesaplanır. Değiştirici işlemler insan onayına düşer.

Ayrıntılı tasarım: [PROJE_SPEC.md](PROJE_SPEC.md) · Karar kayıtları: [docs/adr](docs/adr)

## Durum

Faz 0: iskelet. Kurulum, demo kullanıcıları ve mimari diyagram Faz 10'da bu dosyaya eklenecek.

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
