# ADR-002: Test veritabanı — Testcontainers, Docker yoksa embedded PostgreSQL

- **Durum:** Kabul edildi
- **Tarih:** 2026-12-02
- **Faz:** 1

## Bağlam

Spec, servis entegrasyon testlerinin Testcontainers (PostgreSQL) ile yazılmasını istiyor. Testcontainers Docker gerektirir. Geliştirme makinesinde (Windows 11 Home) şu an Docker kurulu değil; bu durumda Faz 1'in "Testcontainers ile entegrasyon testleri yeşil" kriteri yerelde hiç doğrulanamaz.

H2 gibi bellek içi bir veritabanı seçeneği reddedildi: PostgreSQL'e özgü özellikler (check constraint'ler, `translate`, ileride `jsonb` ve dizi tipleri) farklı davranır ve testler gerçeği yansıtmaz.

## Karar

Testler ve yerel geliştirme, JVM başına tek bir **gerçek PostgreSQL 16** örneği kullanır (`server/src/test/java/.../support/TestDatabase.java`). Mod `depopilot.test.db` sistem özelliğiyle seçilir:

| Mod | Davranış |
|---|---|
| `auto` (varsayılan) | Docker varsa Testcontainers (`postgres:16-alpine`), yoksa embedded PostgreSQL |
| `testcontainers` | Docker zorunlu; yoksa test başlamadan hata verir. **CI bu modu kullanır.** |
| `embedded` | Docker olsa bile embedded PostgreSQL |

Embedded PostgreSQL için `io.zonky.test:embedded-postgres` (2.2.3) ve Maven Central'daki PostgreSQL **16.16** binary'leri kullanılır. Bunlar Docker imajıyla aynı ana sürümdür.

- CI `testcontainers` modunu zorladığı için, yedek yol CI'da bir Docker sorununu gizleyemez.
- Yerelde uygulamayı veritabanı kurmadan çalıştırmak için `TestServerApplication` (`mvnw -pl server spring-boot:test-run`) aynı mekanizmayı kullanır.

## Karşılaşılan sorun

Türkçe Windows'ta sistem yereli `Turkish_Türkiye.1254` ASCII dışı karakter içerdiği için `initdb` çalışmıyor (`locale name ... contains non-ASCII characters`). Embedded örnek bu yüzden `--locale=C` ve UTF-8 kodlamasıyla başlatılır. Bunun sonucu olarak `ORDER BY` metin sıralaması bayt sırasına göre yapılır. Arama, veritabanı locale'inden bağımsız olacak şekilde `TextSearch` ile yapıldığı için davranış değişmez.

## Sonuçlar

- Docker kurulduğunda hiçbir kod değişikliği gerekmeden testler otomatik olarak Testcontainers'a geçer.
- Test bağımlılıklarına dört platformun PostgreSQL binary'leri eklenir (yalnızca test kapsamında, üretim artefaktına girmez).
