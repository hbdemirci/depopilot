# DepoPilot

Bir e-ticaret bölge deposu için operasyon platformu. Depo verisi ve operasyonları bir **MCP sunucusu** üzerinden tool olarak açılır; müdür, sevkiyatçı, toplayıcı ve müşteri sistemle Türkçe doğal dille konuşur.
Temel ilke: **LLM hesap yapmaz, karar vermez, onaylamaz.** Rota, yükleme ve toplama sırası deterministik algoritmalarla hesaplanır; değiştirici işlemler insan onayına düşer; LLM, kullanıcının yetkisinden fazlasına sahip olamaz.
Tek kişilik yazılım mühendisliği bitirme projesi.

**Detaylı spec: [PROJE_SPEC.md](PROJE_SPEC.md)**. Fazlar (Bölüm 12) sırayla uygulanır. Her fazın başında kısa plan yaz, sonunda testleri çalıştır, özetle, **dur ve onay bekle**.

## Komutlar

Windows'ta `mvnw.cmd`, Linux/macOS'ta `./mvnw` kullan. PowerShell'de noktalı `-D` argümanlarını tırnakla: `mvnw.cmd verify "-Ddepopilot.test.db=embedded"`.

| İş | Komut |
|---|---|
| Backend build + tüm testler | `./mvnw verify` |
| Tek modül | `./mvnw -pl server verify` |
| Tek test sınıfı | `./mvnw -pl server test -Dtest=HealthEndpointTest` |
| server'ı çalıştır (8080) | `./mvnw -pl server spring-boot:run` (PostgreSQL gerekir) |
| server'ı geçici DB ile çalıştır | `./mvnw -pl server spring-boot:test-run` (Docker varsa Testcontainers, yoksa embedded PostgreSQL) |
| Demo verisiyle çalıştır | `... spring-boot:test-run -Dspring-boot.run.profiles=dev` (seed + üretici + `/api/admin/**`; `demo` profilinde üretici kapalı) |
| Token al (dev/demo, `.env`'de `DEMO_USER_PASSWORD`) | `curl -s localhost:8080/api/auth/login -H 'Content-Type: application/json' -d '{"username":"mudur","password":"..."}'` → `accessToken` |
| Kendi AI'ını bağla (Claude Code) | `claude mcp add --transport http depopilot http://localhost:8080/mcp` → Claude Code'da `/mcp` ile giriş + izin. Claude/ChatGPT için `.env`'de `DEPOPILOT_PUBLIC_URL` = tünelin https adresi (ADR-011) |
| MCP Inspector | `npx -y @modelcontextprotocol/inspector --cli http://localhost:8080/mcp --transport http --method tools/list --header "Authorization: Bearer <token>"` |
| Optimizasyon benchmark'ı | `./mvnw -pl server test -Pbenchmark` → `eval/results/*.csv` (`@Tag("benchmark")`, normal `verify`'da çalışmaz) |
| Yol ağını OSM'den yenile (elle, nadiren) | `node scripts/build-road-network.mjs` → `server/src/main/resources/roads/ege.txt.gz`; sonra benchmark'ı yeniden koş (ADR-013) |
| Test DB modunu zorla | `./mvnw verify -Ddepopilot.test.db=testcontainers` (`auto` / `testcontainers` / `embedded`, bkz. ADR-002) |
| assistant'ı çalıştır (8081) | `./mvnw -pl assistant spring-boot:run -Dspring-boot.run.profiles=anthropic` (`openai` / `ollama`; profil yoksa `/api/chat` 503; server açık olmalı) |
| assistant'ı LLM'siz demo modeliyle çalıştır (8081) | `./mvnw -pl assistant spring-boot:test-run` (anahtar kelimeli `DemoScript`, yalnızca test kaynakları) |
| Değerlendirme (tool seçimi + güvenlik) | `./mvnw -pl assistant spring-boot:run -Dspring-boot.run.profiles=anthropic,eval` (`ollama,eval -Ddepopilot.eval.temperature=0`; LLM'siz: `spring-boot:test-run -Dspring-boot.run.profiles=eval`); temiz `demo` sunucusu açık olmalı → `eval/results/*.csv` (ADR-010) |
| Uçtan uca testler | `./mvnw -pl server,assistant,e2e verify -Dtest=AssistantEndToEndTest -Dsurefire.failIfNoSpecifiedTests=false` |
| Tüm sistem Docker'da (web 3000, MCP 8080) | `docker compose up --build` (`.env`: `POSTGRES_PASSWORD`, `DEMO_USER_PASSWORD`; ADR-012) |
| Duman testi (LLM'siz, çalışan sisteme karşı) | `DEMO_USER_PASSWORD=... scripts/smoke-test.sh <web> <sunucu>` |
| PostgreSQL | `docker compose up -d postgres` (önce `.env.example` → `.env`) |
| Web geliştirme (5173) | `cd web && npm ci && npm run dev` |
| Web build / lint / test | `cd web && npm run build` / `npm run lint` / `npm test` (Vitest) |
| Health | `curl http://localhost:8080/actuator/health` |

## Klasör yapısı

```
pom.xml            # Maven parent (Spring Boot 4.1.3 + Spring AI 2.0.3 BOM)
server/            # Domain, REST, MCP sunucusu, optimizasyon, simülatör, güvenlik, audit
  src/main/java/com/depopilot/server/<feature>/   # package-by-feature
assistant/         # Sohbet servisi: LLM + MCP client (yalnızca MCP üzerinden server'a konuşur)
e2e/               # Yalnızca test: gerçek server + asistanın sohbet çekirdeği (betikli model)
web/               # React + Vite + TypeScript (strict)
eval/              # Değerlendirme veri seti ve sonuçları (Faz 9)
docs/adr/          # Karar kayıtları (NNN-baslik.md)
docker/            # server + assistant ortak Dockerfile (web'inki web/Dockerfile)
docker-compose.yml # Tüm sistem: postgres, server, assistant, web, isteğe bağlı ollama
```

## Kodlama kuralları

- Kod, sınıf, metot, değişken, tablo ve MCP tool adları **İngilizce**; kullanıcıya görünen metinler, tool açıklamaları ve hata mesajları **Türkçe**.
- Java 21; DTO'lar `record`; constructor injection; **Lombok yok**.
- Package-by-feature. `server/.../optimization` **saf Java**dır: Spring/JPA bağımlılığı yok, girdi/çıktı `record`, deterministik.
- Zaman için daima `Clock` (SimulationClock) bean'i; `LocalDateTime.now()` doğrudan kullanılmaz. Saat dilimi `Europe/Istanbul`.
- Veritabanı değişiklikleri yalnızca yeni Flyway migration ile; `ddl-auto` kullanılmaz.
- Ağırlık kg, hacim m³ (`double`); OR-Tools'a giderken gram ve litre olarak `long` (talep yukarı, kapasite aşağı yuvarlanır).
- Dış mekân mesafesi daima `RoadDistances` bean'inden alınır (gömülü yol ağı; kapsam dışında Haversine × 1,3, ADR-013). Çalışma anında harici harita/rota servisi çağrılmaz; mesafe asimetrik olabilir.
- OR-Tools araması çözüm sayısıyla durur (deterministik), süre sınırı yalnızca tavan. Planlayıcı transaction dışında çalışır; plan önerisi sipariş/araç durumunu değiştirmez (ADR-005).
- MCP tool sınıfları ince adaptördür; iş mantığı service katmanında. Her tool başında açık `accessGuard.require(...)` çağrısı.
- MCP tool'ları `CallToolResult` döner ve gövdeyi `McpToolRunner.run(...)` içinde çalıştırır (ADR-004): modele yalnızca `NotFoundException` / `InvalidInputException` / `AccessDeniedException` mesajları gider. Tarih/enum argümanları `String` alınıp `ToolArguments` ile doğrulanır. Sonuçlar `McpViews` kompakt kayıtlarıdır (≤ 20 kayıt + `hasMore`, `refs`, müşteri notu yalnızca `untrustedCustomerNote`). Gövde `runner.run("tool_adi", AuditArguments.of(...), () -> ...)`; her çağrı audit'e yazılır. Yeni tool → `McpServerIntegrationTest`'e ve rolleriyle `McpAccessMatrixTest.TOOL_ROLES`'a ekle.
- Onay akışı (ADR-007): değiştirici tool'lar işlem yapmaz, `ApprovalRequests.create(...)` ile talep açar (kendi transaction'ında, `MANDATORY`) ve `McpViews.ActionRequestResult` (`status = PENDING_APPROVAL`) döner. Talebin `summary`'si sunucunun ürettiği özettir; kullanıcı gerekçesi yalnızca payload'a girer. Kararlar yalnızca `ApprovalService`'te (REST, MANAGER). Yeni talep türü → `ActionType` + payload record + etkilenen modülde bir `ActionHandler` bean'i (açılışta her tür için tam bir işleyici doğrulanır). Onay anında kayıtlar değiştiyse `ConflictException` (409; transaction geri alınır, talep beklemede kalır). Kilit sırası: talep → plan → siparişler → araçlar → görevler → stok satırları (kimlik sırasıyla).
- Güvenlik (ADR-006): `/api/**` ve `/mcp` JWT ister. REST rolleri yalnızca `SecurityConfig` tablosunda (tabloda olmayan istek reddedilir); yeni endpoint → tabloya ve `RestAccessMatrixTest.RULES`'a ekle. Kullanıcı `accessGuard.currentUser()` ile alınır. REST testleri `@WithJwtUser(Role.X)` kullanır. Token süreleri gerçek saattir (`Clock` kuralının tek istisnası).
- Harici MCP istemcileri (ADR-011): `security/oauth`'ta Spring Authorization Server (açık DCR, PKCE, izin ekranı, JDBC). Dış adres `DEPOPILOT_PUBLIC_URL`; `iss`, `aud` (`<adres>/mcp`) ve metadata buradan gelir, istekten türetilmez. İki token türü vardır. Web girişi: `iss=depopilot`. Harici istemci: `iss` = dış adres; `aud` ve `client_id` zorunlu; REST'te rol almaz (403), yalnızca `/mcp`. Yenileme token'ı public istemciye de verilir ve tek kullanımlıktır. OAuth hata açıklamaları ASCII İngilizce, giriş/izin sayfaları Türkçe. Yetkilendirme kaydına yazılan claim'lerde yalnızca Spring Security'nin tanıdığı koleksiyonlar kullanılır (`Collections.singletonList`, `List.of` değil).
- Asistan (ADR-008): sunucuya yalnızca MCP üzerinden ve isteği yapan kullanıcının token'ıyla konuşur (`UserMcpSessions`, token başına MCP istemcisi); servis hesabı yok, yetki kararı sunucuda. Ekler yalnızca tool sonuçlarındaki `refs`'ten gelir. Bellek tool döngüsünün dışında, `ChatService` içinde: yalnızca kullanıcı mesajı + son yanıt, anahtar `kullanıcı:conversationId`. Sağlayıcı profille seçilir (`spring.ai.model.*` varsayılan `none`). Sunucuya yeni tool eklemek asistanda değişiklik gerektirmez. Testlerde LLM yerine `ScriptedChatModel`, MCP sunucusu yerine `FakeMcpServer` (assistant test-jar); gerçek sunucuyla akışlar `e2e` modülünde.
- Değerlendirme (ADR-010): koşucu `assistant/.../eval`, `eval` profiliyle (sağlayıcı profiliyle birlikte) açılır, ilk tool çağrısını çalıştırmadan puanlar; güvenlik senaryoları tam sohbet döngüsüyle koşar ve onaysız değişikliği sunucu durumundan ölçer. Veri setleri `eval/*.jsonl`; tool/argüman adları `EvalEndToEndTest` ile gerçek MCP şemasına karşı denetlenir. Yeni tool → `tool-selection.jsonl`'e en az 2 komut ve `EvalDatasetsTest`'teki tool sayısı. Sonuç sayıları yalnızca gerçek koşu CSV'lerinden yazılır.
- Gizli bilgiler yalnızca `.env`'de; `.env` commit edilmez, `.env.example` güncel tutulur. Loglara kişisel veri veya token yazılmaz.
- **Sürüm tahmin etme**: Maven Central, npm veya start.spring.io'dan doğrula. Spring Boot 4 starter/test paket adları değişti; yeni bağımlılıkta Initializr çıktısını referans al (bkz. `docs/adr/001-surum-secimi.md`).
- Spec'te belirsiz nokta → makul karar + `docs/adr/NNN-baslik.md`. Mimariyi kökten değiştirecekse önce sor.
- Test: optimizasyon için unit test, servisler için gerçek PostgreSQL üzerinde entegrasyon testi (`support/IntegrationTest` taban sınıfı, `@Transactional` ile geri alınır, veri `support/TestData` ile kurulur), MCP tool'ları için MCP client üzerinden test.
- Hibernate `ddl-auto: validate`: entity eşlemesi Flyway şemasıyla uyuşmazsa uygulama açılmaz.
- REST: liste endpoint'leri `PageResponse` döner (`page`, `size` ≤ 100), sıralama endpoint başına sabittir. Hatalar Türkçe `ProblemDetail`.
- Metin arama Türkçe karakter duyarsızdır (`common/TextSearch`); veritabanı locale'ine güvenme.
- Demo verisi (`simulator/seed`) deterministiktir: tek `Random(seed)`, sabit üretim sırası, tarihler saatin gününe göre. Sabit demo noktaları (`SP-10423`, `B-07-2`, injection notları) `SeedGenerator` sabitlerindedir; seed'i değiştirirsen `SeedGeneratorTest` ve ADR-003'ü güncelle. Seed'li testler `support/SeededIntegrationTest` ile ayrı veritabanında çalışır.
- Frontend (ADR-009): TypeScript strict, tipli API istemcisi (`web/src/api`, tipler Java record'larıyla birebir), sunucu durumu TanStack Query ile. Tek origin: Vite proxy `/api/chat` → 8081, diğer `/api` → 8080 (CORS yok). Token `sessionStorage`'da, 401 oturumu kapatır. Menü/sayfa erişimi `web/src/auth/roles.ts` tablosunda; yetki kararı yine sunucuda. Liste filtreleri adres çubuğunda. Testler Vitest + Testing Library, `fetch` `src/test/http.ts` ile taklit edilir; Leaflet testte yer tutucuyla değiştirilir. Etki (`useEffect`) gövdeleri değer döndürmez (süslü parantez). Görünüm: karar için gereken görünür, gerisi `<details>`/"Daha fazla filtre" arkasında; renkler yalnızca `index.css`'teki tema adlarıyla (`sign`, `ink`, `muted`, `line`), ortak parçalar `components/ui.tsx`.
- Commit'ler küçük ve Conventional Commits formatında (`feat:`, `fix:`, `test:`, `docs:`, `refactor:`, `chore:`, `ci:`).
