# ADR-001: Teknoloji sürümlerinin seçimi

- **Durum:** Kabul edildi
- **Tarih:** 2026-12-02
- **Faz:** 0

## Bağlam

Spec, "Spring AI 2.0.x ile uyumlu" bir Spring Boot 4.x sürümü istiyor ve kütüphane sürümlerinin tahmin edilmeyip resmi kaynaklardan doğrulanmasını şart koşuyor.

Spring Initializr'ın yayınladığı uyumluluk tablosuna göre (`https://start.spring.io/actuator/info`, `bom-ranges.spring-ai`):

| Spring AI | Uyumlu Spring Boot |
|---|---|
| 2.0.3 | `>=4.0.0 and <4.2.0-M1` |
| 2.1.0 | `>=4.2.0-M1 and <4.3.0-M1` |

En güncel Spring Boot sürümü 4.2.0'dır, ancak bu sürüm yalnızca Spring AI 2.1.x ile uyumludur.

## Karar

| Bileşen | Sürüm | Kaynak |
|---|---|---|
| Spring Boot | **4.1.3** (Spring AI 2.0.x ile uyumlu en güncel yama) | start.spring.io, Maven Central |
| Spring AI | **2.0.3** (BOM, parent pom'da) | Maven Central |
| Java hedefi | 21 (`maven.compiler.release`) | Spec |
| Maven / Wrapper | 3.10.2 / 3.3.4 | Initializr'ın ürettiği wrapper |
| PostgreSQL | `postgres:16-alpine` | Docker Hub |
| Vite / React / TypeScript | 8.4 / 19.3 / 7.0 (`create-vite` 9.4.0, `react-ts` şablonu) | npm |
| GitHub Actions | `checkout@v7`, `setup-java@v6`, `setup-node@v7` | GitHub releases |

- CI, Temurin **21** ile derler. Yerelde JDK 21 veya üstü kabul edilir (enforcer kuralı `[21,)`); kaynak her durumda `--release 21` ile derlenir.
- TypeScript 7'de `strict` varsayılan olsa da `tsconfig` dosyalarında açıkça `"strict": true` yazılır.

## Sonuçlar

- Spring AI 2.1'e geçilmek istenirse Spring Boot 4.2 ile birlikte yükseltilmelidir; tek başına yükseltilemez.
- Spring Boot 4 modüler yapıya geçtiği için starter adları değişti (`spring-boot-starter-webmvc`, `spring-boot-starter-webmvc-test`, `spring-boot-starter-actuator-test`) ve test auto-config sınıfları yeni paketlere taşındı (ör. `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`). Yeni bağımlılık eklerken ilgili Boot sürümü için Initializr çıktısı referans alınır.
- Mockito, JDK'nın dinamik agent uyarısını önlemek için surefire'a `-javaagent` olarak verilir.
