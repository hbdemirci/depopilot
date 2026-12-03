# ADR-008: Asistan servisi ve token aktarımı

- Durum: Kabul edildi
- Tarih: 2026-12-03
- İlgili: PROJE_SPEC Bölüm 9.3, 11, 12 (Faz 7); ADR-004, ADR-006, ADR-007

## Bağlam

Faz 7, sohbet servisini (`assistant`, 8081) kuruyor. Spec şunları istiyor:

- `POST /api/chat` uç noktası.
- Spring profiliyle seçilen bir LLM sağlayıcısı.
- Sunucunun `/mcp` uç noktasına bağlanan bir MCP istemcisi.
- Tool sonuçlarındaki `refs` kayıtlarını yanıtın `attachments` listesine toplayan bir dekoratör.
- Konuşma başına son N mesajı tutan bir bellek.

En önemli kural spec 9.3'te: asistan, MCP çağrılarında **son kullanıcının JWT'sini** iletir ve kendine ait yetkili bir
hesabı yoktur. Spec, tool çağrısı başka bir thread'de çalışıyorsa context propagation'ın doğrulanmasını, olmazsa
kullanıcı başına önbelleğe alınmış MCP istemcisinin kullanılmasını istiyor.

Bitti ölçütü iki parça:

- Aynı soru farklı rollerle sorulunca farklı yetki davranışı görülmeli.
- "Yarın teslim edilecek İzmir siparişlerini planla" mesajı bir plan ve bir PendingAction üretmeli, `attachments`
  dönmeli.

## Kararlar

### Token aktarımı

1. **Kullanıcı başına (token başına) MCP istemcisi ve oturumu (`UserMcpSessions`).**
   - Her token'ın kendi `McpSyncClient`'ı vardır. Token, SDK'nın HTTP istek özelleştirme noktasında
     (`httpRequestCustomizer`) istemcinin ürettiği **her** isteğe eklenir: `initialize`, `tools/list`, `tools/call`
     ve oturum düşünce SDK'nın yaptığı yeniden başlatma.
   - Token istemciye bağlı olduğu için thread veya Reactor bağlamına taşınmasına gerek kalmaz.
   - Oturum ilk sohbet isteğinde açılır, çünkü açılışta token yoktur.
   - Oturum şu durumlarda kapanır:
     - token'ın süresi dolunca;
     - 30 dakika kullanılmayınca (`idle-timeout`);
     - en fazla 200 açık oturum sınırı aşılınca (en uzun süredir kullanılmayan kapanır);
     - sunucuya ulaşılamayınca ya da sunucu token'ı reddedince. Bu durumda sonraki istek yeni oturum açar.
   - Harita anahtarı token'ın kendisi değil, SHA-256 parmak izidir.
2. **Context propagation neden seçilmedi.** Kaynak kodda doğrulandı:
   - Spring AI 2.0.3'te tool döngüsü (`ToolCallingAdvisor`) isteği yapan thread'de, senkron çalışır. Yani
     `ThreadLocal` ile token eklemek `tools/call` için çalışırdı.
   - Ama tek, paylaşılan bir istemcinin `initialize`'ı ilk çağıranın bağlamında bir kez yapılır.
   - Sunucu yeniden başlayıp oturum düşünce SDK oturumu arka planda, istek bağlamı olmadan yeniden kurar. Token yoksa
     bu istek 401 alır.
   - Ayrıca tek bir MCP oturumunu birden çok kullanıcıyla paylaşmak, MCP güvenlik önerilerine aykırıdır.
   - Kullanıcı başına oturumda tool listesi de kullanıcının token'ıyla alınır. Sunucu ileride tool listesini role göre
     süzerse (spec 15) model yalnızca kullanıcının tool'larını görür.
3. **Asistanın kendi yetkisi yok.**
   - Gelen JWT, sunucunun JWKS'i ile ve sunucuyla aynı kurallarla doğrulanır (ADR-006 #4): RS256, `iss`, `exp`,
     boş olmayan `sub`, bilinen `role`.
   - Bu doğrulama yetki için değildir: doğrulanmamış istek LLM'e hiç ulaşmaz ve model maliyeti doğmaz.
   - Yetki kararını her tool çağrısında sunucu verir. Sunucu token'ı reddederse (401/403) kullanıcıya 401 döner.
   - Token loglara yazılmaz; `ChatUser.toString` token'ı içermez.

### Tool adaptörü ve ekler

4. **Kendi `McpToolCallback`'imiz.** Spring AI'ın `SyncMcpToolCallback`'i yerine kullanılır:
   - Tool adları sunucudaki gibi kalır. Spring AI'ın önek üreteci kullanılmaz; ikinci kullanıcının tool'larını
     yeniden adlandırırdı.
   - Sunucunun Türkçe hatası (`isError`) modele `{"error": "..."}` olarak gider. JSON-RPC hatası (ör. şemaya uymayan
     argüman) da modele gider ki model düzeltebilsin.
   - Ağ hatası sohbeti 503 ile, yetki hatası 401 ile durdurur.
   - Oturum düştüyse (sunucu yeniden başladı) çağrı bir kez tekrarlanır.
5. **Ek toplayıcı (`AttachmentCollectingToolCallback`).**
   - Her istek için yeni bir toplayıcı oluşur.
   - Tool sonucu modele değiştirilmeden gider. Sonuçtaki `refs` (`type`, `id`, varsa `key`) sırası korunarak ve
     tekrarsız biçimde eklenir.
   - Ekler yalnızca sunucunun ürettiği referanslardır; modelin metninden çıkarılmaz. Model bir kayıt uyduramaz.
6. **Tool döngüsü sınırı.**
   - Bir istekte aynı tool en çok 8 kez, toplamda en çok 20 tool çağrılır.
   - Sınır aşılınca `ToolCallingAdvisor` İngilizce bir mesajı yanıt olarak döndürür (finish reason
     `toolCallLimitExceeded`). Asistan bunu yakalar ve kullanıcıya Türkçe 422 döner.
   - Model yalnızca isteğe verilen tool'ları çağırabilir (Spring AI varsayılanı).

### Bellek ve prompt

7. **Bellek tool döngüsünün dışında, `ChatService` içinde yönetilir.**
   - Spring AI'ın `MessageChatMemoryAdvisor`'ı kullanılmaz, çünkü:
     - Anthropic'in düşünme bloklarını ayrı asistan mesajları olarak belleğe yazar.
     - Kullanıcı mesajını model çağrısından önce yazar; başarısız istek bellekte yetim mesaj bırakır.
   - Belleğe yalnızca kullanıcının mesajı ve modelin son yanıtı, başarılı istekten sonra yazılır.
   - Bu sayede:
     - Pencere bir tool çağrısını sonucundan ayıramaz.
     - Eski tool sonuçları (güvenilmeyen müşteri notları dahil) sonraki isteklere taşınmaz.
     - Güncel veri için tool yeniden çağrılır.
     - Sağlayıcı değişse de bellek geçerli kalır.
8. **Bellek anahtarı `kullanıcı adı:conversationId`.**
   - Başka bir kullanıcı aynı kimlikle bu belleği okuyamaz.
   - Pencere son 20 mesajdır (10 soru-yanıt). Değer çift olmak zorundadır, böylece pencere hiçbir zaman bir yanıtla
     başlamaz.
   - En fazla 1000 konuşma bellekte tutulur; en uzun süredir kullanılmayan unutulur. Veritabanı yoktur, yeniden
     başlatınca konuşmalar silinir.
9. **System prompt** spec 11'deki taslağın geliştirilmiş hâlidir. Eklenen kurallar:
   - onay yalnızca web arayüzünden verilir;
   - yetkiyi model tahmin etmez;
   - hatalar uydurulmadan aktarılır;
   - kimlikler tool sonucundan aynen kullanılır;
   - kartlarda gösterilen tablolar yanıtta tekrar yazılmaz;
   - konu dışı isteklere kısa yanıt verilir.

   Prompt'a kullanıcının **rolü** eklenir (adı eklenmez), ardından sunucunun `initialize` yanıtındaki talimatlar
   gelir. Metin şablon olarak işlenmez.

### Sağlayıcılar ve HTTP API

10. **Sağlayıcı Spring profiliyle seçilir.**

    | Profil | Model (varsayılan) | Ayar |
    |---|---|---|
    | `anthropic` | `claude-opus-5-5` | `max-tokens: 16000`; `ANTHROPIC_API_KEY`, `ANTHROPIC_MODEL` |
    | `openai` | `gpt-5-mini` | `OPENAI_API_KEY`, `OPENAI_MODEL` |
    | `ollama` | `qwen3:8b` (tool desteği var) | `OLLAMA_BASE_URL`, `OLLAMA_MODEL` |

    - Varsayılan olarak hiçbir model açılmaz (`spring.ai.model.*: none`). Profil yoksa uygulama açılır ve
      `/api/chat` 503 döner. Birden çok profil açılırsa uygulama başlamaz.
    - Anahtarlar yalnızca `.env`'dedir.
    - Anthropic için çalışma zamanında seçenek verilmez; verilirse yapılandırılan model, kütüphanenin varsayılanıyla
      ezilir.
    - Yanıt tek parça JSON olduğu için akış (streaming) kullanılmaz. 16000 token, akışsız isteğin süre sınırının
      altındadır.
11. **Model yanıtı.**
    - Anthropic'te ilk sonuç cevabın kendisidir; düşünme blokları yanıta girmez.
    - Reddetme (`refusal`, OpenAI'da `content_filter`) ve boş yanıt sabit Türkçe metne çevrilir.
    - Spring AI 2.0.3, Anthropic'in sunucu tarafı yedek model (`fallbacks`) ayarını desteklemez. Bu yüzden reddetmede
      kullanıcıya sabit "yardımcı olamıyorum" yanıtı gider.
    - Sağlayıcı hatası 502 döner. Hata mesajı istem içeriği barındırabileceği için loglara yalnızca türü yazılır.
12. **`POST /api/chat`.**
    - Gövde `{conversationId?, message}`. `conversationId` 1–64 karakterdir (harf, rakam, `-`, `_`); boşsa yeni UUID
      üretilir.
    - `message` boş olamaz, en fazla 2000 karakterdir.
    - Yanıt `{conversationId, reply, attachments: [{type, id, key?}]}`.
    - Uç nokta giriş yapmış her rol içindir; tabloda olmayan her istek reddedilir.
    - Hatalar Türkçe ProblemDetail'dir:

    | Kod | Durum |
    |---|---|
    | 400 | Geçersiz istek |
    | 401 | Token yok/geçersiz ya da sunucu reddetti |
    | 403 | Tablo dışı istek |
    | 422 | Tool sınırı aşıldı |
    | 502 | Model hatası |
    | 503 | Model yapılandırılmamış ya da sunucuya ulaşılamıyor |

### Testler ve derleme

13. **Asistan modülü testleri.**
    - Gerçek MCP istemcisi, gömülü Tomcat üzerindeki sahte bir MCP sunucusuna bağlanır (SDK'nın Streamable HTTP
      servlet'i). Sunucu her isteğin `Authorization` ve `Mcp-Session-Id` başlığını kaydeder.
    - LLM yerine betikli bir model (`ScriptedChatModel`) kullanılır.
    - Doğrulananlar:
      - her oturumun tek bir token taşıdığı;
      - eklerin toplandığı;
      - belleğin kullanıcıya bağlı olduğu ve tool mesajı içermediği;
      - sınırlar ve hata kodları;
      - her profilin doğru modeli açtığı.
14. **`e2e` modülü.**
    - Gerçek sunucu RANDOM_PORT'ta, demo verisiyle çalışır. Yanında asistanın sohbet çekirdeği ve betikli model vardır.
    - Token'lar `/api/auth/login`'den alınır ve asistanın doğrulayıcısıyla gerçek JWKS'e karşı doğrulanır.
    - Doğrulananlar:
      - DISPATCHER ve MANAGER için PROPOSED plan, PENDING `APPROVE_PLAN` talebi, `SHIPMENT_PLAN` ve `PENDING_ACTION`
        ekleri ile audit kaydı;
      - PICKER ve CUSTOMER için aynı sorunun sunucuda reddedilmesi (plan ve talep oluşmaz, audit `success = false`);
      - dört rolün paralel isteklerinde her audit kaydının doğru kullanıcıya ve role yazılması.
15. **Derleme değişiklikleri.**
    - `server` ve `assistant` çalıştırılabilir jar'ı `-exec` sınıflandırıcısıyla yazar, ana jar düz kalır. İkisi de
      test-jar üretir.
    - `e2e`, asistanın geçişli bağımlılıklarını dışlar. Böylece LLM starter'ları sunucunun bağlamına girmez.
    - İki jar da `application.yml` taşıdığı için sınıf yolunda sunucu önce gelir. Test bunu doğrular.

## Sonuçlar

- Bitti ölçütü uçtan uca testle sağlanıyor. Asistan, kullanıcısından fazla yetkiye sahip olamıyor: her tool çağrısı
  kullanıcının kendi token'ıyla gidiyor ve sunucuda yetki kontrolünden geçiyor.
- **Bilinen sınırlar:**
  - Her etkin kullanıcı sunucuda bir MCP oturumu tutar. Boşta kalan oturum 30 dakikada kapanır.
  - Bellek süreç içindedir. Birden çok asistan örneği paylaşılan bir bellek gerektirirdi; bu proje için gerekmiyor.
  - Gerçek modellerle doğruluk ve maliyet ölçümü Faz 9'dadır (değerlendirme veri seti).
- Spring AI sürümü yükseltilirken şu davranışlar yeniden doğrulanmalı:
  - tool döngüsünün thread'i;
  - sınır aşımında dönen yanıt;
  - Anthropic yanıtındaki sonuç sırası.
