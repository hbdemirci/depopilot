# ADR-012: Docker ile paketleme

- Durum: Kabul edildi
- Tarih: 2026-12-22
- İlgili: PROJE_SPEC Faz 10; ADR-002, ADR-008, ADR-009, ADR-011

## Bağlam

Temiz bir makinede `.env` doldurulup `docker compose up` ile bütün sistem açılmalı: PostgreSQL, sunucu, asistan, web
(nginx) ve isteğe bağlı yerel model (Ollama). Geliştirme makinesinde Docker kurulu değil.

## Kararlar

1. **Sunucu ve asistan için tek Dockerfile** (`docker/backend.Dockerfile`, `MODULE` argümanı). İki modül de aynı
   şekilde derlenen, aynı şekilde çalışan birer Spring Boot jar'ıdır.
   - Çalışma imajı Alpine değil, `eclipse-temurin:21-jre`: OR-Tools'un native kütüphaneleri glibc ister.
   - Süreç root olmayan bir kullanıcıyla çalışır.
   - Testler imaj derlemesinde koşmaz; CI'da ayrı iştedir.
2. **Tek origin nginx'te.** `/api/chat` asistana, diğer `/api` sunucuya gider, gerisi React uygulamasıdır. Vite
   proxy'siyle aynı kural (ADR-009). Asistan dışarı port açmaz. Sunucunun 8080 portu MCP istemcileri için açıktır.
   nginx, `/oauth2` yollarını taşımaz: OAuth adresleri `DEPOPILOT_PUBLIC_URL`'den, yani sunucudan gelir (ADR-011).
3. **Varsayılan sunucu profili `demo`.** Veritabanı kalıcı bir volume'dedir; seed yalnızca boş veritabanına yüklenir.
   Demo tarihleri ilk açılış gününe göredir. Bu yüzden başka bir gün sunum yapılacaksa veri yenilenmelidir
   (`/api/admin/demo/reset` ya da `docker compose down -v`).
4. **Yerel model `ollama` compose profilinde.** `.env.example` profili açık verir; böylece temiz makinede sohbet
   ücretli anahtar olmadan çalışır. Model ayrı bir servisle bir kez indirilir. Bilgisayarda kurulu Ollama, GPU'yu
   doğrudan kullandığı için genelde daha hızlıdır; `OLLAMA_DOCKER_URL` ile o seçilir.
5. **Sağlık denetimi `bash` ile** (`/dev/tcp`). İmajda `curl` ya da `wget` bulunduğuna güvenilmez.
6. **Duman testi: `scripts/smoke-test.sh`.** LLM gerektirmez. Web yönlendirmesini, iki servisin 401'ini, rol
   ayrımını ve MCP üzerinden plan önerisini (OR-Tools native kütüphanesi) sınar. CI'daki `docker` işi imajları
   derler, sistemi açar ve bu testi koşar.

## Doğrulama

**Yapılan** (Windows, Docker'sız):

- Dockerfile'daki Maven komutu, yalnızca imaja kopyalanan dosyalarla temiz bir klasörde çalıştırıldı.
- Çıkan iki jar, `.env` okumadan, compose'daki ortam değişkenleriyle ve şifreli gerçek bir PostgreSQL 16'ya karşı
  açıldı. Sağlık denetimi komutu ve duman testi geçti (web tarafında nginx yerine Vite).

**CI'da** (GitHub Actions, 2026-12-24, commit `2f2c030`): `docker` işi imajları derledi, `docker compose up` ile
PostgreSQL, sunucu, asistan ve web'i (nginx) açtı; duman testi geçti. Aynı koşuda backend testleri Testcontainers ile
geçti.

**Yapılmayan:** Compose'un `ollama` profili ve Docker içinden yerel modelle sohbet denenmedi (CI'da LLM yok).
