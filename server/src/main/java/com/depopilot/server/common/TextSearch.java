package com.depopilot.server.common;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import java.util.Locale;

/**
 * Türkçe karakterlere duyarsız metin arama. "kulaklık", "KULAKLIK" ve "kulaklik" aynı sonucu verir.
 * Veritabanı tarafında aynı katlama {@code translate + lower} ile yapılır; böylece veritabanının
 * locale ayarından bağımsızdır.
 */
public final class TextSearch {

    private static final String TURKISH_CHARS = "İIıŞşĞğÜüÖöÇç";
    private static final String ASCII_CHARS = "iiissgguuoocc";

    private TextSearch() {
    }

    /** Arama terimini veritabanındaki katlanmış ifadeyle karşılaştırılabilir hale getirir. */
    public static String fold(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (char c : text.trim().toCharArray()) {
            int i = TURKISH_CHARS.indexOf(c);
            sb.append(i >= 0 ? ASCII_CHARS.charAt(i) : c);
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    /** {@code like} için kalıp: katlanmış terim, joker karakterleri kaçışlanmış ve iki yanı {@code %}. */
    public static String containsPattern(String text) {
        String folded = fold(text).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + folded + "%";
    }

    /** Bir metin sütununun katlanmış hali: {@code lower(translate(col, 'İIı...', 'iii...'))}. */
    public static Expression<String> folded(CriteriaBuilder cb, Expression<String> column) {
        Expression<String> translated = cb.function("translate", String.class, column,
                cb.literal(TURKISH_CHARS), cb.literal(ASCII_CHARS));
        return cb.lower(translated);
    }

    public static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }
}
