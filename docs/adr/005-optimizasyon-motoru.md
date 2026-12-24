# ADR-005: Optimizasyon motoru ve plan önerisi

- Durum: Kabul edildi
- Tarih: 2026-12-02
- İlgili: PROJE_SPEC Bölüm 7, 12 (Faz 4)

## Bağlam

Spec, sevkiyat planını (araç atama + durak sırası) OR-Tools ile hesaplamayı, sonucu basit bir yöntemle
karşılaştırmayı, toplama rotası için iki heuristik sunmayı ve bunları bir benchmark ile ölçmeyi istiyor. LLM hiçbir
hesap yapmaz: `propose_shipment_plan` tool'u yalnızca girdiyi doğrular ve hazır hesaplanmış sonucu döner. Bu fazda
plan yalnızca **PROPOSED** olarak kaydedilir; onay akışı (PendingAction) Faz 6'dadır (ADR-007).

## Kararlar

### Paket ve bağımlılık

1. **`optimization` saf Java.** `geo`, `routing`, `picking` alt paketleri Spring/JPA bilmez; girdi/çıktı `record`,
   sonuç deterministik. Spring tarafı (`planning` paketi) problemi kurar, planlayıcıyı çağırır ve sonucu kaydeder.
2. **OR-Tools 9.15.6755** (`com.google.ortools:ortools-java`, Maven Central'dan doğrulandı). Artefakt beş platformun
   native jar'larını da çeker; protobuf BOM'dan 4.36.2'ye yönetilir. Native kütüphane `Loader.loadNativeLibraries()`
   ile geçici dizine açılır. **Faz 10'da fat-jar içinden yüklemenin çalıştığı doğrulanmalı** (gerekirse
   `spring-boot-maven-plugin` `requiresUnpack`).

### Mesafe ve birimler

3. **Karayolu mesafesi**, matris metre cinsinden `long`. **24 Aralık'ta değişti (ADR-013):** mesafeler gömülü
   OpenStreetMap yol ağından hesaplanır. Önceki yöntem (Haversine × 1,3 yol katsayısı) yalnızca ağın kapsamadığı
   noktalarda kullanılır. Depo konumu yapılandırmadan gelir (38,43 / 27,42).
4. **Birim dönüşümü.** Talep gram ve litreye **yukarı**, kapasite **aşağı** yuvarlanır (1e-6 tolerans). Böylece
   tamsayı modelde sığan bir yük gerçekte de sığar.
5. **Aynı müşterinin siparişleri tek durak.** Durak = müşteri; durakta birden fazla sipariş olabilir.

### Model

6. **Durak sınırı (`max-stops-per-route`, varsayılan 30).** Ek bir "stops" boyutu. Bu olmadan OR-Tools tek araca
   100+ durak verip tüm şehri tek turda geziyordu; sınır vardiya süresinin yerine geçen basit bir vekildir ve iki
   yönteme de aynen uygulanır (karşılaştırma adil kalır).
7. **Araç boyutuyla artan sabit maliyet.** En küçük hacimli araç taban maliyeti (50 km) öder, en büyüğü 2 katını;
   arası hacimle doğrusal. Tek tip sabit maliyette OR-Tools küçük yükler için kamyon seçiyor ve doluluk %5–20'ye
   düşüyordu. Bu değişiklikten sonra doluluk basit yöntemle aynı düzeyde.
8. **Bırakma cezası** sipariş başına 10.000 km (ekspres ×2). Hiçbir araç sığmıyorsa sipariş düşer ve plan yine de
   üretilir. Ceza her yol ve sabit maliyetten kat kat büyük olduğundan sığabilen sipariş pratikte düşürülmez
   (yerel arama olduğu için kesin garanti değil; düşen sipariş `CAPACITY` nedeniyle raporlanır).
9. **Arama.** İlk çözüm `PATH_CHEAPEST_ARC`, iyileştirme `GUIDED_LOCAL_SEARCH`. Durma koşulu **çözüm sayısı (300)**,
   süre sınırı (5 sn) yalnızca emniyet tavanı. Kalibrasyon (200 sipariş, bu makine): GLS saniyede 100–200 çözüm
   üretiyor; kalite 200–300 çözümden sonra düzleşiyor; 5 sn ile 60 sn arasındaki fark ~%0,5 km. Süreye bağlı durma
   makine hızına göre farklı sonuç verirdi; çözüm sayısıyla durma deterministiktir. Entegrasyon testleri süre sınırını
   60 sn'ye çıkarır ki yavaş makinede de çözüm sayısı sınırı tetiklensin.
10. **Basit yöntem (baseline).** Duraklar ekspres önce, sonra en erken sipariş, sonra müşteri kimliği sırasıyla
    küçükten büyüğe sıralı araçlara **First Fit** ile (ağırlık, hacim, durak sınırı) atanır; her araç içinde rota
    en yakın komşu ile kurulur (eşitlikte küçük düğüm). Karşılaştırma iki yöntemi aynı `RoutingInstance` üzerinde
    çalıştırır.

### Plan önerisi (`PlanningService`)

11. **Aday siparişler:** durum `NEW`, teslim tarihi **≤** istenen gün (gecikenler dahil), müşteri şehri istenenler
    arasında. Şehir adı Türkçe karakter duyarsız eşlenir; "İzmir, Manisa" gibi virgüllü girdi ayrılır.
12. **Stok ayırma** öncelik sırasıyla (ekspres → oluşturulma → sipariş no): serbest stok = eldeki toplam −
    `PLANNED`/`PICKING` siparişlerin kalemleri. Stoğu yetmeyen sipariş `INSUFFICIENT_STOCK` nedeniyle plana
    alınmaz, sonraki siparişler denenmeye devam eder. **Faz 6'da değişti (ADR-007 #12):** ayrılmış stok artık
    onaylı planların bekleyen (TODO) toplama görevleridir; toplanmış kalemler raftan zaten düşülmüştür.
13. **Araçlar:** `AVAILABLE` ve aynı teslim günü için `APPROVED` bir planda olmayanlar. Açık araç listesi plaka
    (boşluk ve büyük/küçük harf yok sayılır) ya da kimlikle eşlenir; bakımdaki veya rezerve araç Türkçe hatayla
    reddedilir.
14. **Transaction ayrımı:** okuma transaction'ı → çözüm (transaction dışında, bağlantı tutulmaz) → yazma
    transaction'ı. OR-Tools birkaç saniye sürebilir.
15. **Kalıcılık:** `V3__shipment_plans.sql` ile `shipment_plan`, `shipment`, `shipment_stop`,
    `shipment_stop_order`. Metrikler, basit yöntem metrikleri, düşen siparişler ve şehirler `jsonb`
    (`@JdbcTypeCode(SqlTypes.JSON)`); bunlar sorgulanmayan, plana ait anlık görüntülerdir. Detay okumada N+1'i
    önlemek için `hibernate.default_batch_fetch_size: 64`.
16. **Karşılaştırma sunucuda.** Araç farkı, km farkı yüzdesi ve Türkçe özet cümlesi (ör. "Basit plana göre aynı
    sayıda araçla %51,7 daha az km.") sunucuda hesaplanır; model bunu aynen aktarır.
17. **MCP sonucu kompakttır:** araç başına plaka, durak/sipariş sayısı, km, doluluk ve uğranan ilçeler. Koordinat ve
    durak listesi modele gitmez; web arayüzü `refs` (`SHIPMENT_PLAN`) ve `GET /api/plans/{id}` ile haritayı çizer.
18. **Şema doğrulaması:** MCP SDK argümanları tool gövdesinden önce JSON şemasına göre doğrular (ör. `cities` için
    tek string → hata). Bu hata modele `isError` olarak döner ve model düzeltebilir; ayrıca ele almıyoruz.

### Toplama rotası

19. **Koridor farkında mesafe.** Aynı koridorda `|y1 − y2|`; farklı koridorlarda `|x1 − x2|` + ön veya arka ara
    koridordan dolaşmanın kısası. Paketleme istasyonu ön ara koridorda (x = 13,5).
20. **S-şekli:** soldan sağa ve sağdan sola denenir, kısası seçilir; tek sayıda koridorda son koridora girilip geri
    dönülür. **En yakın komşu + 2-opt** (ilk iyileştirme), deterministik. Referans olarak giriş sırası.

### Benchmark

21. `OptimizationBenchmarkTest` `@Tag("benchmark")` ile işaretli ve normal `verify`'dan hariç; `-Pbenchmark` profili
    yalnızca onu çalıştırır (~30 sn). Seed 1–5 × 50/100/200 sipariş (seed verisinden karıştırılmış, tüm şehirler) ve
    10/20/40 toplama noktası. Çıktı `eval/results/optimization.csv` ve `eval/results/picking.csv`.

## Sonuçlar (5 seed ortalaması)

Km değerleri karayolu mesafesidir (ADR-013, 24 Aralık koşusu).

| Sipariş | Yöntem | Araç | Toplam km | Ağırlık dol. | Hacim dol. | Süre | km farkı (min / ort / maks) |
|---|---|---|---|---|---|---|---|
| 50 | Basit | 2,0 | 2193 | %30,5 | %35,8 | ~0 ms | |
| 50 | OR-Tools | 2,0 | 1340 | %30,4 | %35,8 | 0,9 sn | −%33,4 / −%38,6 / −%43,8 |
| 100 | Basit | 3,0 | 3322 | %42,3 | %51,5 | ~0 ms | |
| 100 | OR-Tools | 3,0 | 1703 | %42,3 | %51,5 | 1,1 sn | −%47,2 / −%48,7 / −%52,6 |
| 200 | Basit | 4,0 | 4733 | %56,9 | %71,8 | ~0 ms | |
| 200 | OR-Tools | 4,0 | 2038 | %51,6 | %67,1 | 2,4 sn | −%54,0 / −%56,8 / −%60,4 |

| Nokta | Giriş sırası | S-şekli | En yakın komşu + 2-opt |
|---|---|---|---|
| 10 | 306 m | 208 m (−%31,6) | 167 m (−%45,1) |
| 20 | 534 m | 266 m (−%49,8) | 227 m (−%57,3) |
| 40 | 1071 m | 306 m (−%71,3) | 283 m (−%73,5) |

Araç sayısı iki yöntemde aynı çıkıyor: bu örneklerde bağlayıcı kısıt durak sınırı (⌈durak / 30⌉), kapasite değil.
Kazanç km'de; sipariş sayısı arttıkça büyüyor. Süreler bu makinede ölçüldü ve CSV'de ayrıca yer alıyor.

## Sonuçlar ve sınırlar

- Zaman penceresi ve vardiya süresi yok (durak sınırı vekil). Yol ağının sınırları: ADR-013.
- Plan önerisi sipariş veya araç durumunu değiştirmez; aynı gün için birden çok PROPOSED plan olabilir. Onay,
  reddetme, süresi dolma ve sipariş durumlarının `PLANNED`'a geçmesi Faz 6'da (ADR-007); aynı siparişleri içeren
  önerilerden ilk onaylanan kazanır, diğerleri bayat sayılıp 409 alır.
- Toplama heuristikleri plan onayında kullanılıyor: görevler en yakın komşu + 2-opt ile sıralanıyor (ADR-007 #13).
