package com.depopilot.server.warehouse;

import com.depopilot.server.common.TextSearch;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Kullanıcının yazdığı raf adresi: raf ({@code B-07}, bütün seviyeler) ya da lokasyon ({@code B-07-2}).
 *
 * @param level belirtilmediyse {@code null}
 */
public record ShelfCode(String aisle, int bay, Integer level) {

    /** "a4" (kâğıt boyutu) raf sayılmasın diye tek haneli raf numarası ayraç ister. */
    private static final Pattern PATTERN = Pattern.compile("([a-j])(?:[ -](\\d{1,2})|(\\d{2}))(?:[ -](\\d))?(?: raf\\p{L}*)?");

    /** Metnin tamamı bir raf adresiyse döner; ürün adı ya da SKU ise boştur. */
    public static Optional<ShelfCode> parse(String text) {
        Matcher m = PATTERN.matcher(TextSearch.fold(text));
        if (!m.matches()) {
            return Optional.empty();
        }
        int bay = Integer.parseInt(m.group(2) != null ? m.group(2) : m.group(3));
        Integer level = m.group(4) == null ? null : Integer.valueOf(m.group(4));
        return Optional.of(new ShelfCode(m.group(1).toUpperCase(Locale.ROOT), bay, level));
    }

    /** Standart yazım: {@code B-07} ya da {@code B-07-2}. */
    public String code() {
        String shelf = "%s-%02d".formatted(aisle, bay);
        return level == null ? shelf : shelf + "-" + level;
    }
}
