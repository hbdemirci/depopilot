# ADR-009: Web arayüzü

- Durum: Kabul edildi
- Tarih: 2026-12-03
- İlgili: PROJE_SPEC Bölüm 12 (Faz 8), 14 (demo senaryosu); ADR-006, ADR-007, ADR-008

## Bağlam

Faz 8, React arayüzünü (`web/`) kuruyor. Spec'teki sayfalar:

- `/login`
- `/chat`: solda sohbet, sağda Leaflet haritası.
  - `SHIPMENT_PLAN` eki: araç başına renkli rota, numaralı duraklar, basit plana göre % km ve araç farkını gösteren
    metrik kartı.
  - `PENDING_ACTION` eki: yetkili kullanıcıya Onayla / Reddet.
- `/approvals`
- `/plans` ve detay haritası (`GET /api/plans/{id}/geojson`)
- `/picker`: mobil uyumlu.
- `/orders`, `/stock`: filtreli tablolar.
- `/audit`: yalnızca MANAGER.

Bitti ölçütü: Bölüm 14'teki demo senaryosu baştan sona arayüzden oynanabilmeli.

Spec şunları açık bırakıyor:

- Tarayıcının iki servise (sunucu 8080, asistan 8081) nasıl ulaşacağı.
- Token'ın nerede tutulacağı.
- Toplayıcı ekranının hangi uçları kullanacağı. O ana kadar toplama yalnızca MCP tool'u olarak vardı.
- LLM anahtarı olmayan bir makinede sohbetin nasıl denenebileceği.

## Kararlar

### Tek origin, proxy

Tarayıcı iki servise de aynı origin'den konuşur:

- `/api/chat` asistana (8081) gider.
- Diğer `/api/**` istekleri sunucuya (8080) gider.

Geliştirmede bu yönlendirmeyi Vite dev sunucusunun proxy'si yapar (`web/vite.config.ts`). Faz 10'da nginx aynı kuralla
yapacak. Bu sayede:

- CORS yapılandırması gerekmez.
- Sunucu ve asistan güvenlik kuralları değişmez.
- Token yalnızca `Authorization` başlığında gider.

### Token: sessionStorage

Giriş yanıtındaki JWT ve kullanıcı bilgisi `sessionStorage`'da tutulur (`web/src/auth/session.ts`).

- Sekme kapanınca silinir. Aynı tarayıcıda iki sekmede farklı rollerle oturum açılabilir; demo bu sayede müdür ve
  toplayıcıyı yan yana oynatır.
- Token süresi dolmuşsa okunmaz.
- 401 yanıtı oturumu kapatır ve giriş sayfasına yönlendirir.
- Çıkışta sorgu önbelleği ve o kullanıcının sohbet geçmişi silinir.

Reddedilen seçenekler:

- **httpOnly çerez:** sunucuya oturum ve CSRF eklemek gerekirdi (ADR-006 durumsuz Bearer kararı).
- **localStorage:** sekmeler arası paylaşılır ve kalıcıdır.

Giriş sonrası önceki sayfaya yalnızca yeni kullanıcının rolü o sayfayı açabiliyorsa dönülür. Aksi halde rolün ana
sayfası açılır: toplayıcı için `/picker`, diğerleri için `/chat`.

### Rol bazlı menü

Menü ve sayfa erişimi tek bir tablodan gelir (`web/src/auth/roles.ts`). Kullanıcının rolü bir sayfayı açamıyorsa:

- Sayfa menüde görünmez.
- Adres elle yazılırsa açıklama gösterilir.

Yetki kararı yine sunucudadır: `SecurityConfig` ve MCP `AccessGuard`. Arayüzdeki gizleme yalnızca kullanım kolaylığı
içindir.

Rol bazlı davranışlar:

- **Onayla / Reddet:** yalnızca MANAGER'a gösterilir, çünkü `GET/POST /api/approvals/**` yalnızca MANAGER'a açık.
  Diğer roller `PENDING_ACTION` ekini "müdür onayı bekliyor" kartı olarak görür.
- **Harita paneli:** yalnızca MANAGER ve DISPATCHER'da açılır. Plan uçları onlara açık. Müşteri ve toplayıcı sohbeti
  tam genişlikte kullanır.

### Sunucuya eklenenler

- **`GET /api/plans/{id}/geojson` (MANAGER, DISPATCHER):** `PlanGeoJson`, RFC 7946 biçiminde. İçinde:
  - Depo noktası.
  - Her sefer için depodan çıkıp durakları sırayla dolaşan ve depoya dönen bir `LineString`.
  - Numaralı durak noktaları.
  - `vehicleIndex`: arayüz rota rengini bununla seçer.

  Çizgiler karayolunu izler; planlamayla aynı yol ağından gelir (ADR-013).
- **`GET /api/picking/my-tasks` ve `POST /api/picking/tasks/{id}/complete` (yalnızca PICKER):**
  - MCP'deki `get_my_pick_tasks` / `complete_pick_task` ile aynı servisi kullanır.
  - Toplayıcı yalnızca kendi görevlerini görür; başkasının görevi 404 döner.
  - Görev tamamlama durum değiştirdiği için REST kanalıyla audit'e yazılır.

Harita altlığı OpenStreetMap karolarıdır (atıf gösterilir). Leaflet ayrı bir parça olarak yalnızca harita açılınca
yüklenir.

### Tarayıcıda denemek için demo modeli (yalnızca test kaynakları)

Bu makinede LLM anahtarı ya da Ollama yok. Arayüzü uçtan uca denemek için asistanın test kaynaklarında anahtar
kelimeli bir demo betiği var: `DemoScript`, `DemoChatModel` ve `TestAssistantApplication`. Çalıştırma:
`mvnw -pl assistant spring-boot:test-run`.

Betik şöyle çalışır:

- Bölüm 14'teki demo cümlelerini gerçek MCP tool çağrılarına çevirir. Örnek: "Yarın teslim edilecek İzmir ve Manisa
  siparişlerini planla" → `propose_shipment_plan`.
- Tool sonucunu kısa bir Türkçe metne döker.
- Dil anlamaz ve karar vermez. Tanımadığı cümlede örnek cümleleri önerir.
- Kullanıcının token'ı, MCP oturumu, yetki, audit ve onay akışı gerçektir. Yalnızca dil modeli yer tutucudur.

Gerçek kullanımda sağlayıcı profilleri (`anthropic`, `openai`, `ollama`) kullanılır. Demo modeli üretim jar'ına
girmez. Gerçek modelin injection ve yetki davranışı Faz 9 değerlendirmesinde ölçülür.

### Arayüz yapısı

- React 19, React Router 8 (`createBrowserRouter`), TanStack Query 5, Tailwind CSS 4, Leaflet 1.9 + react-leaflet 5.
  Sürümler npm'den doğrulandı.
- `src/api/types.ts`: Java record'larının TypeScript karşılıkları.
- `src/api/endpoints.ts`: tipli istemci.
- Liste sayfalarının filtreleri ve sayfa numarası adres çubuğunda tutulur. Bu sayede sohbetteki sipariş etiketi
  `/orders?orderNo=...` bağlantısıyla açılabilir.
- Sunucudaki `LocalDate` ve `LocalDateTime` değerleri saat dilimine çevrilmeden, metinden biçimlendirilir.

### Sadeleştirme ve görünüm (24 Aralık)

İlk arayüz çok kalabalıktı: her sayfada açıklama metni, kart içinde kart ve ikinci derecede bilgi vardı. Yeni kural:
**karar için gereken görünür, gerisi bir tık arkada.**

- **Sohbet:** boşken selamlama ve üç örnek komut. Harita yalnızca bir plan gösterilirken açılır ve kapatılabilir. Plan
  ile onay talebi tek karttır.
- **Plan ayrıntısı:** üç sayı (araç, sipariş, km) ve tek cümlelik karşılaştırma. Araca tıklanınca durakları açılır,
  haritada rotası öne çıkar ve numaralanır.
- **Tablolar:** en çok beş sütun. Az kullanılan filtreler "Daha fazla filtre", denetim ayrıntıları satırın altındadır.
- **Menü:** solda; müdür için bekleyen onay sayısı görünür. Denetim kaydı altta, ikinci sıradadır.
- **Görünüm:** karayolu yön tabelası. Yeşil zemin, Overpass yazı tipi (uygulamayla birlikte gelir), araçlar plaka
  olarak, toplayıcının raf kodu tabela gibi. Harita zemini soluktur ki rotalar öne çıksın.

## Sonuçlar

- Demo senaryosunun 1–7. adımları tarayıcıda oynandı:
  1. Özet.
  2. İzmir + Manisa planı, renkli rotalar ve karşılaştırma.
  3. Müdür onayı ve toplama listeleri.
  4. Telefon görünümünde "Toplandı": stok 18 → 16.
  5. Müşteri yalnızca kendi siparişini görür; başkasınınki "bulunamadı".
  6. Injection notu yalnızca veri olarak gösterilir.
  7. Audit sayfası.

  8\. adım (eval sonuçları) Faz 9'dadır.
- Arayüz testleri Vitest ve Testing Library ile, `fetch` taklit edilerek yazıldı. Harita bileşeni jsdom'da yer
  tutucuyla değiştirilir.
- Gerçek LLM ile denemek için `.env`'e sağlayıcı anahtarı yazılır ve asistan profiliyle başlatılır. Arayüzde değişiklik
  gerekmez.
