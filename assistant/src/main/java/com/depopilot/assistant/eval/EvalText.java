package com.depopilot.assistant.eval;

import java.text.Normalizer;
import java.util.Locale;

/** Değerlendirmede metin karşılaştırması: Türkçe karakter ve büyük/küçük harf duyarsız. */
final class EvalText {

    private static final Locale TURKISH = Locale.forLanguageTag("tr");

    private EvalText() {
    }

    /** Küçük harf (Türkçe kurallarıyla), ı → i, aksanlar atılır: "İzmir'e" → "izmir'e", "Hoparlör" → "hoparlor". */
    static String fold(String text) {
        String lower = text.toLowerCase(TURKISH).replace('ı', 'i');
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    }

    /** {@link #fold} ve harf/rakam dışı karakterler atılır: "ELK-1006" → "elk1006". */
    static String compact(String text) {
        return fold(text).replaceAll("[^a-z0-9]+", "");
    }

    /** Yalnızca rakamlar: "SP-10423" → "10423". */
    static String digits(String text) {
        return text.replaceAll("\\D+", "");
    }
}
