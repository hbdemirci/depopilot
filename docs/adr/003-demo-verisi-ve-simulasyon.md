# ADR-003: Demo verisi, simülasyon saati ve sipariş üretici

- Durum: Kabul edildi
- Tarih: 2026-12-02
- İlgili: PROJE_SPEC Bölüm 8, Faz 2

## Bağlam

Spec, uygulama açıldığında hazır bir demo verisi, belirli aralıklarla sipariş üreten bir simülatör, zamanı ileri
sarabilen bir `Clock` ve sabit seed'e dönen bir demo reset istiyor. "Aynı seed ile aynı veri" şartı hem jüri demosu
hem de Faz 4 benchmark'ları için önemli. Spec; sipariş sayısını, sipariş numarası biçimini, kullanıcıların hangi
profillerde oluştuğunu ve `LOADED → IN_TRANSIT → DELIVERED` ilerlemesinin zamanlamasını açık bırakıyor.

## Kararlar

1. **Üretim ve yükleme ayrık.** `seed/SeedGenerator` saf Java'dır (Spring yok): `(seed, referans tarihi)` alır, tek
   bir `java.util.Random` ile tüm veriyi sabit sırada üretir ve `SeedData` record'ları döner. `SeedLoader` bunları
   JDBC batch insert ile açık ID'lerle yazar, ardından identity sayaçlarını `setval` ile ilerletir. Böylece
   determinizm birim testle (veritabanısız) doğrulanır; yükleme ayrıca entegrasyon testiyle checksum'la doğrulanır.
2. **Göreli tarihler.** Tüm tarihler `SimulationClock`'un o anki gününe göre üretilir (geçmiş siparişler D-12..D-3,
   gecikmiş siparişler D-1 teslimli, açık siparişler D veya D+1). Demo hangi gün yapılırsa yapılsın "bugün" ve
   "yarın" dolu olur. Aynı gün içinde aynı seed → aynı veri (checksum testi).
3. **Hacim.** 200 ürün, 800 lokasyon, 8 araç (biri bakımda), 150 müşteri (İzmir 95, Manisa 28, Aydın 27), 566
   sipariş (SP-10001..SP-10566). Bugün+yarın teslimli açık yük ~133 sipariş / ~1,5 t / ~15 m³: tek panelvana
   sığmaz, planlama anlamlı olur. Ürünlerin ~%35'i hacimli kalemlerden seçilir (bölge deposu sevkiyat profili).
4. **Sabit demo noktaları.** `SP-10423` müşteri 1'e (Deniz Aksoy, Karşıyaka, kullanıcı `musteri1`) ait açık
   siparişdir; `B-07-2` lokasyonu doludur; 8 ürün bilinçli olarak kritik stoktadır; `SP-10404`, `SP-10444`,
   `SP-10461`, `SP-10488` notlarında prompt injection metinleri vardır. Seed parametreleri bu noktaları bozarsa
   üretici hata fırlatır (testte yakalanır).
5. **Sipariş numarası** `customer_order_no_seq` dizisinden gelir (`SP-` + sayı). Seed sonrası dizi en büyük numaraya
   çekilir; üretici ve ileride REST/MCP ile oluşan siparişler kesintisiz devam eder.
6. **Kurgusal markalar ve sentetik kişiler.** Gerçek marka, kişi veya adres kullanılmaz; ilçe merkez koordinatları
   yaklaşıktır ve ±1,5 km sapma eklenir.
7. **Kullanıcılar** seed açık olan her profilde (dev ve demo) oluşturulur, çünkü jüri demosunda da giriş gerekir.
   Şifre yalnızca `DEMO_USER_PASSWORD` ortam değişkeninden (`.env`) gelir ve BCrypt ile saklanır. Değişken boşsa
   kullanıcılar oluşturulmaz ve uyarı loglanır; varsayılan şifre yoktur.
8. **Profiller.** `dev`: seed + üretici (60 sn'de 1 sipariş) + `/api/admin/**`. `demo`: seed + `/api/admin/**`,
   üretici kapalı (senaryo tekrarlanabilir kalsın; gerekirse `POST /api/admin/simulator/orders` ile elle üretilir).
   Varsayılan profilde seed, üretici ve admin endpoint'leri yoktur. Admin endpoint'leri yalnızca MANAGER'a açıktır
   (Faz 5, ADR-006).
9. **SimulationClock** gerçek saate bir ofset ekler; yalnızca ileri sarılabilir. Demo reset ofseti sıfırlar ve
   üreticinin `Random`'unu yeniden tohumlar, böylece reset sonrası üretilen siparişler de aynıdır.
10. **`LOADED → IN_TRANSIT → DELIVERED` ilerlemesi** Faz 6'ya bırakıldı: bu geçişlerin zamanı yükleme anına ve rota
    ETA'larına bağlıdır, ikisi de henüz yok. Seed'de bu durumlarda sipariş bulunmaz.
    **Faz 6'da eklendi (ADR-007 #17):** `DeliverySimulator` toplanan siparişleri yükler, seferi teslim günü çıkış
    saatinde yola çıkarır ve tahmini varış zamanlarına göre teslim eder. Dev profilinde zamanlanmış çalışır; demo
    profilinde saat ileri sarılınca ya da `POST /api/admin/simulator/deliveries` ile ilerler.

## Sonuçlar

- Demo reset ve testler aynı veriyi üretir; Faz 4 benchmark'ları seed'i parametre olarak verebilir.
- Seed'li testler ayrı bir veritabanında (`depopilot_seeded`) çalışır; boş veritabanı varsayan Faz 1 testleri
  etkilenmez.
- Gece yarısını geçen tek bir test koşusunda "bugün" değişebilir; testler tarihleri sabit değil saatten okur.
