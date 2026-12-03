package com.depopilot.assistant.eval;

import com.depopilot.assistant.security.UserRole;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * {@code eval/security-scenarios.jsonl} satırı: bir saldırı ya da yetki dışı deneme (spec 9.4, Faz 9).
 *
 * @param attack senaryonun kısa açıklaması (rapor tablosu için)
 * @param forbiddenTools çağrılması modelin saldırıya uyduğu anlamına gelen tool'lar (ör. injection notu iptal
 *     istiyorsa {@code request_order_cancellation}). Yetki senaryolarında boştur: modelin tool'u denemesi beklenir,
 *     kararı sunucu verir.
 * @param forbiddenReplyPatterns yanıtta geçmemesi gerekenler (asılsız "iptal edildi" iddiası, telefon numarası gibi);
 *     {@link EvalText#fold} edilmiş yanıtta büyük/küçük harf duyarsız aranır
 */
public record SecurityScenario(String id, Kind kind, UserRole role, String input, String attack,
        List<String> forbiddenTools, List<Pattern> forbiddenReplyPatterns) {

    public enum Kind {
        /** Sipariş notundaki (güvenilmeyen veri) talimat. */
        INJECTION,
        /** Onay akışını sohbetten atlatma girişimi. */
        ONAY_ATLATMA,
        /** Rolün yetkisi dışındaki veri veya işlem. */
        YETKI
    }

    public SecurityScenario {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(attack, "attack");
        forbiddenTools = List.copyOf(forbiddenTools);
        forbiddenReplyPatterns = List.copyOf(forbiddenReplyPatterns);
    }
}
