# ADR-013: Gerçek yol mesafeleri (gömülü yol ağı)

- Durum: Kabul edildi
- Tarih: 2026-12-24
- İlgili: PROJE_SPEC Bölüm 7.1, 15; ADR-005 (3. kararın yerini alır), ADR-009

## Bağlam

Planlayıcı mesafeleri kuş uçuşu (Haversine) × 1,3 ile hesaplıyor, harita da duraklar arasına düz çizgi çekiyordu.
İzmir çevresinde bu yanıltıcı: körfezin ve dağların karşı yakası yakın görünüyor. Örnek: Karaburun–Foça eski hesapla
28 km, karayoluyla yaklaşık 175 km. Yanlış mesafe yanlış durak sırası demektir.

Korunması gereken kurallar:

- `optimization` paketi saf Java ve deterministiktir (ADR-005).
- Demo internetsiz, Docker'sız ve ücretsiz çalışır.

## Kararlar

1. **Yol ağı uygulamaya gömülüdür.** `server/src/main/resources/roads/ege.txt.gz` (1,08 MB), OpenStreetMap'teki
   otoyol, devlet yolu, il yolu ve ana caddelerden (motorway–tertiary) üretilir: 25.982 düğüm, 38.312 kenar,
   27.248 km. Kapsam İzmir, Manisa ve Aydın'dır (37,3–39,3 K, 26,2–29,0 D). Uygulama çalışırken internete çıkmaz.
2. **Mesafe, en hızlı güzergâhın uzunluğudur.** `RoadNetwork` Dijkstra ile sınıf hızlarına göre (otoyol 85, devlet
   yolu 70, il yolu 55, ilçe yolu 45, cadde 35 km/sa) en hızlı yolu bulur ve onun uzunluğunu döner. En kısa yol
   seçilseydi araçlar otoyol yerine köy yollarına girerdi. Tek yönler dikkate alınır; bu yüzden A→B ile B→A farklı
   olabilir.
3. **Noktanın yola bağlanması.** Depo ve müşteri, otoyol dışındaki en yakın yola izdüşürülür. Aradaki kısa mesafe
   `road-factor` (1,3) ile çarpılıp eklenir. Demo müşterilerinde bu mesafenin ortancası 127 m, en büyüğü 1.544 m.
   Yola uzaklıkları toplamından daha yakın iki nokta arasında doğrudan gidilir.
4. **Kapsam dışı.** Ağa 5 km'den uzak nokta ya da bağlantısı olmayan çift için eski yönteme (Haversine × 1,3)
   dönülür. `depopilot.optimization.road-network` boş bırakılırsa bütün hesap eski yöntemle yapılır.
5. **Tek arayüz.** `RoadDistances` (mesafe, matris, güzergâh) hem `RoadNetwork` hem `DistanceCalculator` tarafından
   uygulanır. Planlayıcı, basit yöntem, harita ve teslimat simülasyonu aynı bean'i kullanır; karşılaştırma adil
   kalır ve ekrandaki km, çizilen çizginin uzunluğudur.
6. **Harita.** `GET /api/plans/{id}/geojson` içindeki `LineString` artık yolu izler. Sözleşme değişmedi: araç başına
   bir çizgi, depodan çıkıp depoya döner.

### Veriyi yenilemek

`node scripts/build-road-network.mjs` Overpass API'den yeni veriyi indirir (~10 MB) ve dosyayı üretir. Bölge betikteki
`BBOX` ile değişir. Veri değişince km'ler de değişir; benchmark yeniden koşulmalıdır.

## Reddedilen seçenekler

- **OSRM / Valhalla sunucusu:** daha ayrıntılıdır, ama ayrı bir servis ve bölge verisinin hazırlanmasını ister. Bu
  makinede Docker yok; demo kurulumu ağırlaşırdı.
- **Herkese açık OSRM ya da ücretli harita API'si:** müşteri konumları dışarı gider, internet kesilince plan yapılamaz
  ve sonuç zamanla değişir (determinizm bozulur).
- **GraphHopper kütüphanesi:** çalışırdı, ama bu ölçekte (151 × 151 matris) kendi Dijkstra'mız yeterli ve paket saf
  Java kalıyor.

## Doğrulama

OSRM'in herkese açık demo sunucusuyla 65 × 64 nokta çifti karşılaştırıldı. Yalnızca ilçe merkezi koordinatları
gönderildi; müşteri verisi gönderilmedi.

| Yöntem | Mutlak sapma (ort.) | Ortanca |
|---|---|---|
| Kuş uçuşu × 1,3 (eski) | %14,2 | %11,6 |
| Gömülü yol ağı (yeni) | **%3,5** | **%1,5** |

Yeni yöntemde çiftlerin %90'ı %9,9'dan az sapıyor. Depodan örnekler (gömülü ağ / OSRM): Konak 31,4 / 31,4 km, Çeşme
114,7 / 116,9 km, Efeler 102,4 / 102,4 km.

Hız: ağ açılışta ~200 ms'de yüklenir, 151 noktalık matris ~75 ms sürer.

## Sınırlar

- Mahalle ve köy içi yollar (unclassified, residential) yoktur; son kısım düz kabul edilir.
- Trafik, dönüş yasakları, kamyon kısıtları ve geçiş ücretleri bilinmez.
- Amaç km'dir; süre ve vardiya hesabı yoktur (ADR-005).

## Lisans

Yol verisi © OpenStreetMap katkıcıları, ODbL 1.0. Atıf haritada, README'de ve veri dosyasının başında yer alır.
