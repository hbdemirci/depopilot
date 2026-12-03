# ADR-004: MCP sunucusu tasarımı (okuma tool'ları)

- Durum: Kabul edildi (karar 2 ADR-006 ile güncellendi)
- Tarih: 2026-12-02
- İlgili: PROJE_SPEC Bölüm 6, 9; Faz 3

## Bağlam

Spec, Spring AI MCP server starter ile Streamable HTTP üzerinden okuma tool'ları, iki resource ve iki prompt istiyor.
Tool'lar ince adaptör olmalı, kompakt JSON dönmeli, hatada exception sızdırmamalı, kayıt referanslarını `refs` ile,
müşteri notunu `untrustedCustomerNote` ile vermeli. Kimlik doğrulama Faz 5'te geliyor.

## Kararlar

1. **Starter ve protokol.** `spring-ai-starter-mcp-server-webmvc` (Spring AI 2.0.3, MCP Java SDK 2.1.0). Jar'daki
   konfigürasyon metadata'sından doğrulandı: `spring.ai.mcp.server.protocol` varsayılanı `streamable`, uç nokta
   `spring.ai.mcp.server.streamable-http.mcp-endpoint` varsayılanı `/mcp`. Sunucu `sync` tipinde. Anotasyonlar
   `org.springframework.ai.mcp.annotation` paketindeki `@McpTool`, `@McpToolParam`, `@McpResource`, `@McpPrompt` ve
   `@McpArg`.
2. **Yalnızca `local` profilinde açık.** `application.yml` içinde `spring.ai.mcp.server.enabled=false`;
   `application-local.yml` açar. Demo verisiyle çalıştırmak için `dev,local` ya da `demo,local` kullanılır. Kapalıyken
   `/mcp` yoktur (404, testle doğrulandı). Faz 5'te JWT ile korunup her profilde açılacak.
   **Faz 5'te değişti (ADR-006):** `local` profili kaldırıldı; `/mcp` her profilde açık ve JWT ister.
3. **Hata yönetimi bizde.** Spring AI, tool metodundan fırlayan `RuntimeException` mesajını (kök nedenle birlikte)
   modele `isError` sonucu olarak iletiyor; bu SQL veya kütüphane mesajlarını sızdırabilir. Bu yüzden tool metotları
   `CallToolResult` döner ve gövde `McpToolRunner` içinde çalışır. Yalnızca `NotFoundException`,
   `InvalidInputException` ve `AccessDeniedException` mesajları (Türkçe) modele gider. Diğer hatalar loglanır ve modele
   genel bir Türkçe mesaj döner. Audit (Faz 5) aynı noktaya eklenecek.
4. **Argümanlar metin olarak alınır.** Tarih ve enum parametreleri `String`'dir ve `ToolArguments` ile doğrulanır.
   Böylece hatalı girdide Jackson'ın İngilizce dönüşüm hatası yerine geçerli değerleri sayan Türkçe bir mesaj döner.
   Tarihte `bugün`, `yarın` ve `dün` de kabul edilir, çünkü model bugünün tarihini bilmeyebilir; `get_daily_summary`
   tarihi de verir. Enum'larda kod adı (`NEW`) ya da Türkçe etiket (`Yeni`) kabul edilir. `limit` 1..20 aralığına
   çekilir.
5. **Kompakt görünümler.** `McpViews` modelin ihtiyacı olmayan alanları (koordinat, iç kimlik, nanosaniye) çıkarır.
   `null` alanlar yazılmaz. Listeler en fazla 20 kayıt döner; toplam sayı ve `hasMore` her zaman vardır. Boş sonuç
   hata değildir: `message` alanıyla açıklanır.
6. **`refs` biçimi:** `{type, id, key}`. `id` veritabanı kimliğidir. `key` REST'te kullanılan iş anahtarıdır (sipariş
   no, SKU, plaka); web arayüzü ek sorgu yapmadan kayda gidebilsin diye spec'teki örneğe eklendi. Plan ve onay gibi iş
   anahtarı olmayan kayıtlarda `key` yazılmaz.
7. **Rol kontrolü baştan.** Her tool ve resource gövdesi `accessGuard.require(...)` ile başlar. Roller spec 6.2'den
   alınmıştır. Faz 3'te kullanıcı sabit `LOCAL_DEVELOPER`'dır (MANAGER). CUSTOMER'ın yalnızca kendi siparişini görmesi
   servis katmanında (`OrderService.getVisibleOrder`) uygulanır. Başkasının siparişi için "bulunamadı" denir, böylece
   sipariş numarasının varlığı sızdırılmaz.
8. **Prompt injection.** Müşteri notu yalnızca `get_order_status` sonucunda ve `untrustedCustomerNote` alanında döner;
   listelerde not yoktur. Sunucu `instructions` metni ve tool açıklaması bu alandaki talimatlara uyulmamasını söyler.
9. **Kapsam.** `get_plan` (Faz 4) ve `get_my_pick_tasks` (Faz 6) ilgili kayıtlar oluşunca eklenecek.
   `get_daily_summary` içindeki "bekleyen onaylar" onay akışıyla (Faz 5) gelecek.
   **Faz 6'da tamamlandı (ADR-007):** aksiyon tool'ları, `get_my_pick_tasks`, `complete_pick_task` ve özetteki bekleyen
   onaylar eklendi. Aksiyon sonuçları `status = PENDING_APPROVAL` ve `PENDING_ACTION` ref'i döner.
10. **Test istemcisi.** Entegrasyon testi, Spring AI MCP client'ın da kullandığı MCP Java SDK istemcisiyle
    (`McpClient.sync` + `HttpClientStreamableHttpTransport`) gerçek HTTP portuna bağlanır. Spring AI client
    starter'ının auto-configuration'ı sunucu test context'ine eklenmedi. Spring AI client tarafı assistant modülünde
    (Faz 7) kullanılacak.

## Sonuçlar

- MCP Inspector CLI (`@modelcontextprotocol/inspector` 2.17.0) ile `tools/list`, `tools/call`, `resources/list`,
  `resources/read` ve `prompts/list` doğrulandı.
- Spring AI'nin hata iletme davranışı değişse bile tool'lar etkilenmez, çünkü hata sonucu bizde üretilir.
