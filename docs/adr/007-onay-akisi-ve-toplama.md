# ADR-007: Onay akışı, toplama listeleri ve teslimat simülasyonu

- Durum: Kabul edildi
- Tarih: 2026-12-03
- İlgili: PROJE_SPEC Bölüm 6.3, 7.3, 10, 12 (Faz 6); ADR-003 #10, ADR-004 #9, ADR-005

## Bağlam

Faz 6'ya kadar `propose_shipment_plan` yalnızca PROPOSED plan kaydediyordu. Hiçbir değiştirici işlem yoktu.
Spec şunları istiyor:

- Aksiyon tool'ları `PendingAction` açsın.
- Onay ve red yalnızca REST üzerinden, MANAGER rolüyle yapılsın. MCP'de onay tool'u olmasın.
- Plan onayında toplama listeleri üretilsin ve toplayıcılara dağıtılsın.
- 24 saatte karar verilmeyen talepler EXPIRED olsun.

Bitti ölçütü uçtan uca akıştır: öneri → onay → toplama listesi → görev tamamlama → stok hareketi → sipariş PICKED.
Spec bazı ayrıntıları açık bırakıyor:

- Eşzamanlılık
- Bayat plan
- Stok ayırma
- Toplayıcı ataması
- İptalde toplanmış ürün
- Teslimat zamanlaması

## Kararlar

### Onay talebi

1. **`pending_action` tablosu.**
   - **`payload`** jsonb'dir. Her tür kendi record'una çevrilir: `PlanApprovalPayload`, `StockAdjustmentPayload`,
     `CancelOrderPayload`.
   - **`summary`** sunucunun ürettiği Türkçe özettir. Kullanıcının yazdığı **gerekçe özete konmaz**; yalnızca
     payload'da durur. Onay kartını okuyan müdür ya da modele giden sonuç, enjekte metni "sistem metni" gibi görmez.
   - **Diğer alanlar:** `requested_by`, `requester_role`, `requested_via` (MCP/REST), `expires_at`, `decided_by`,
     `decided_at` ve `decision_note` (onayda sonuç notu, redde gerekçe, süre dolumunda açıklama).
   - **Veritabanı kısıtları:**
     - Karar alanları yalnızca karar verilmişse doludur.
     - Bir plan için tek APPROVE_PLAN talebi vardır.
     - Bir sipariş için tek bekleyen iptal talebi vardır.
2. **Süre**
   - `depopilot.approval.ttl` simülasyon saatiyle ölçülür; varsayılan 24 saattir. Demo sırasında saat ileri
     sarılınca talepler de dolar.
   - Süre iki yerde denetlenir:
     - Zamanlanmış iş (`expiry-check-interval`, 1 dk) dolan talepleri kapatır.
     - Karar anında süresi dolmuş talep EXPIRED olarak kaydedilir ve 409 döner.
3. **Talep açma ve karar ayrıdır.**
   - `ApprovalRequests` talep açar ve arar. Talebi açan servisler bunu kendi transaction'larında çağırır; ör. plan
     kaydıyla talep aynı transaction'da oluşur.
   - `ApprovalService` karar verir: listeler, onaylar, reddeder, süresi dolanları kapatır.
   - Bu ayrım şu döngüyü önler: işleyiciler talep de açar, karar servisi de işleyicilere bağlıdır.
4. **İşleyici SPI'ı (`ActionHandler<P>`).**
   - Her talep türü için tam bir işleyici bean'i vardır; açılışta doğrulanır.
   - İşleyici, etkilediği modülde yaşar:
     - APPROVE_PLAN ve CANCEL_ORDER işleyicileri `picking`'dedir, çünkü toplama listesini yönetirler.
     - STOCK_ADJUSTMENT işleyicisi `warehouse`'tadır.
   - Paketler arası bağımlılık tek yönlüdür: `picking → planning → approval` ve `warehouse → approval`.
   - Planlama, ayrılmış stoğu `warehouse.StockReservations` arayüzünden okur; arayüzü toplama modülü uygular.
5. **Onay transaction'ı.**
   - Talep satırı `FOR UPDATE` ile kilitlenir. İşleyici aynı transaction'da çalışır.
   - İşleyici `ConflictException` fırlatırsa her şey geri alınır ve talep **beklemede kalır**. Bu istisna
     `InvalidInputException`'dan türer; REST'te 409 "İşlem yapılamadı" döner.
   - İşleyici iki durumda `ConflictException` fırlatır:
     - Kayıtlar öneriden sonra değişmiştir.
     - Stok ya da toplayıcı yoktur.
   - Müdür bu durumda talebi reddedip yeniden önerir.
   - Zaten karar verilmiş talep de 409 döner.
6. **Kilit sırası** her işlemde aynıdır: talep → plan → siparişler (kimlik sırasıyla) → araçlar → görevler → stok
   satırları (kimlik sırasıyla). Eşzamanlı onay, tamamlama, iptal ve düzeltme birbirini bekler; kilitlenme
   (deadlock) olmaz.
7. **Yetki ve audit.**
   - Kararlar yalnızca şu endpoint'lerle verilir; hepsi yalnızca MANAGER'a açıktır (`SecurityConfig` tablosu):
     - `GET /api/approvals`
     - `GET /api/approvals/{id}`
     - `POST /api/approvals/{id}/approve`
     - `POST /api/approvals/{id}/reject`, gövdede zorunlu `reason` (≤ 300 karakter)
   - Onay ve red, `AuditService.audited` ile REST kanalından audit'e yazılır; başarısız deneme de yazılır.
   - Filtrenin 403 ile reddettiği istek controller'a ulaşmaz ve audit'e yazılmaz (bilinen sınır).

### MCP tool'ları

8. **Sonuç biçimi.**
   - Aksiyon tool'ları şunları döner:
     - `status = "PENDING_APPROVAL"`, `actionId`, `summary`, `expiresAt`
     - `refs`: önce `PENDING_ACTION`, sonra ilgili kayıt
   - `propose_shipment_plan` da aynı `status`'ü döner. Planın kendi durumu `planStatus` alanındadır.
   - `get_plan` `status` alanı taşımaz; `planStatus`, `approvedBy` ve `actionId` döner.
   - Sunucu talimatlarına bir kural eklendi: PENDING_APPROVAL sonucunda modelin "yapıldı" demesi yasak.
9. **Yeni tool'lar.**

   | Tool | Roller | Not |
   |---|---|---|
   | `request_stock_adjustment(sku, locationCode, delta, reason)` | M, D | |
   | `request_order_cancellation(orderNo, reason)` | M, D, C | Müşteri yalnızca kendi siparişi için; başkasınınki "bulunamadı". Bekleyen talep varsa yenisi açılmaz (`alreadyRequested`). |
   | `get_my_pick_tasks()` | P | |
   | `complete_pick_task(taskId)` | P | Doğrudan işlem, spec'e göre düşük risk. |

   `get_daily_summary` bekleyen onayları içerir: sayı ve en yeni 5 talep. Gerekçe ve payload modele verilmez.
   `get_order_status` siparişin son iptal talebinin durumunu içerir.

### Plan onayı ve toplama listeleri

10. **APPROVE_PLAN etkileri:**
    - Plan APPROVED olur ve `approvedBy` yazılır.
    - Siparişler PLANNED olur.
    - Her sefer için bir toplama listesi üretilir.
    - Araç durumu değişmez. Araç, onaylı plandaki teslim günü için rezervedir (ADR-005). Sefer yola çıkınca
      ON_ROUTE olur (spec 10).
11. **Bayat plan.** Onay anında aşağıdakilerden biri olursa 409 döner ve hiçbir şey değişmez:
    - Plandaki bir sipariş artık NEW değildir; ör. başka plan onaylanmıştır ya da sipariş iptal edilmiştir.
    - Bir araç artık AVAILABLE değildir.
    - Bir araç o gün için başka onaylı plandadır.
    - Serbest stok yetmez.
    - Aktif toplayıcı yoktur.

    Aynı siparişleri içeren iki öneri vardır; ilk onaylanan kazanır.
12. **Stok ayırma.**
    - Bekleyen (TODO) toplama görevleri stoğu raf düzeyinde ayırır. Planlamanın serbest stoğu `eldeki − bekleyen
      görevler` olarak hesaplanır. Bu, ADR-005'teki "PLANNED/PICKING sipariş kalemleri" yaklaşımının yerini alır.
    - Stok, görev tamamlanınca raftan düşer (PICK hareketi).
    - Kalem için raf seçimi:
      - Tek bir raf kalemi karşılıyorsa paketleme istasyonuna en yakın olan seçilir; eşitlikte kod sırası.
      - Karşılamıyorsa en çok serbest stoğu olan raftan başlanarak bölünür.
    - Rafın serbest stoğu `raftaki − bekleyen görevler − bu onayda ayrılanlar` olarak hesaplanır.
13. **Sıra ve atama.**
    - Görevler koridor duyarlı en yakın komşu + 2-opt ile sıralanır (spec 7.3, 3. yöntem). `walkingDistanceM`
      kaydedilir.
    - Listeler aktif toplayıcılara "sırayla" dağıtılır: bitmemiş listesi en az olana, eşitlikte kullanıcı adı
      sırasıyla. Bu, yük dengeli bir round-robin'dir ve deterministiktir.
14. **Görev tamamlama.**
    - Yalnızca atanmış toplayıcı tamamlar; başkasının görevi "bulunamadı" olur.
    - Siparişin ilk görevi tamamlanınca sipariş PICKING, son görevi tamamlanınca PICKED olur. Tek görevli sipariş
      doğrudan PICKED olur.
    - Liste durumu OPEN → IN_PROGRESS → DONE ilerler.
    - Raftaki fiziksel stok yetmezse 409 döner ve toplayıcıya müdüre bildirmesi söylenir. Düzeltme talebi
      bekleyen görevlere takılmaz; sayım gerçeği yansıtır.
    - Sonuç sıradaki görevi (`next`) içerir.

### İptal ve stok düzeltme

15. **CANCEL_ORDER** yalnızca LOADED'dan önce uygulanır (spec 5). Onay anında sipariş hâlâ iptal edilebilir değilse
    409 döner. Onayın etkileri:
    - Bekleyen görevler CANCELLED olur.
    - Toplanmış görevler aynı rafa iade edilir (RETURN hareketi, referans sipariş no).
    - Liste durumları güncellenir.

    Fiziksel iadenin paketleme alanından rafa yapıldığı varsayılır (basitleştirme).
16. **STOCK_ADJUSTMENT** kuralları:
    - `delta ≠ 0` ve `|delta| ≤ 10 000` olmalıdır.
    - Raf, talep anında da onay anında da eksiye düşemez. Onay anında düşecekse 409 döner.
    - ADJUSTMENT hareketinin referansı `PA-<talep no>`, yazanı onaylayan müdürdür.

### Teslimat simülasyonu (ADR-003 #10'u kapatır)

17. `DeliverySimulator`, onaylı plandaki her seferi simülasyon saatine göre ilerletir:
    - **Yükleme:** iptal edilmemiş siparişlerin hepsi PICKED ise siparişler LOADED olur.
    - **Çıkış:** teslim günü `departure-hour` (09:00) geldiyse sefer ve siparişler IN_TRANSIT, araç ON_ROUTE olur.
      Sefer önceki çalışmada yüklendiyse çıkış anı planlanan saattir, bu çalışmada yüklendiyse şimdiki zamandır.
    - **Teslim:** varış zamanı geçen duraktaki siparişler DELIVERED olur. Varış zamanı şöyle hesaplanır: önceki
      noktadan yol mesafesi ÷ ortalama hız (40 km/s), üstüne durak başına 10 dakika teslim süresi.
    - **Dönüş:** depoya dönüş zamanı geçince sefer COMPLETED, araç AVAILABLE olur.

    Siparişlerinin hepsi iptal edilmiş sefer yola çıkmadan tamamlanır.

    Ne zaman çalışır:
    - `simulator.enabled` (dev profili) iken zamanlanmış çalışır.
    - Demo profilinde `POST /api/admin/clock/advance` sarmadan hemen sonra çalıştırır.
    - `POST /api/admin/simulator/deliveries` tek bir çalışma tetikler.

    Hesap deterministiktir.

## Sonuçlar

- Spec'in uçtan uca akışı gerçek HTTP üzerinden test edildi (`FulfillmentFlowTest`):
  1. Sevkiyatçı MCP ile plan önerir.
  2. Müdür REST ile onaylar (gerçek JWT). Sevkiyatçının token'ı 403 alır.
  3. Toplayıcılar MCP ile tüm görevleri tamamlar.
  4. PICK hareketleri ve stok düşüşü doğrulanır; tüm siparişler PICKED olur.
- Onay, red, süre dolumu, bayat plan, geri alma, düzeltme ve iade senaryoları `ApprovalFlowTest`'te test edildi.
- Prompt injection testi, modelin enjekte talimata uyduğu en kötü durumu canlandırır: iptal ve stok sıfırlama
  istenir. Sonuç yalnızca PENDING_APPROVAL olur. Hiçbir sipariş veya stok değişmez; müdür olmayan token onaylayamaz.
- Bilinen sınırlar:
  - Toplayıcı ve onay kartı için web/REST ekranları Faz 8'dedir.
  - Toplama listesi yeniden atanamaz. Kısmi toplama yoktur: görev ya tamamen alınır ya hiç.
  - Teslim edilmiş planın durumu APPROVED kalır; seferler COMPLETED olur.
  - Filtrenin reddettiği onay denemesi audit'e yazılmaz.
