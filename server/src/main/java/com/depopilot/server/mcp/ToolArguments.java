package com.depopilot.server.mcp;

import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.Labeled;
import com.depopilot.server.common.TextSearch;
import com.depopilot.server.order.OrderService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Modelden gelen tool argümanlarını doğrular ve dönüştürür; hatalar Türkçe {@link InvalidInputException}. */
final class ToolArguments {

    private static final Pattern ORDER_NO = Pattern.compile("SP-\\d{1,9}");

    private ToolArguments() {
    }

    static String requireText(String value, String name) {
        if (!TextSearch.hasText(value)) {
            throw new InvalidInputException("'" + name + "' boş olamaz.");
        }
        return value.trim();
    }

    static String optionalText(String value) {
        return TextSearch.hasText(value) ? value.trim() : null;
    }

    static String orderNo(String value) {
        String normalized = OrderService.normalizeOrderNo(requireText(value, "orderNo"));
        if (!ORDER_NO.matcher(normalized).matches()) {
            throw new InvalidInputException(
                    "Geçersiz sipariş numarası: '" + value.trim() + "'. Sipariş numaraları SP-10423 biçimindedir.");
        }
        return normalized;
    }

    /**
     * Tarih: {@code YYYY-AA-GG} ya da göreli ifade ({@code bugün}, {@code yarın}, {@code dün}; İngilizceleri de).
     * Boşsa {@code null}.
     */
    static LocalDate optionalDate(String value, LocalDate today) {
        if (!TextSearch.hasText(value)) {
            return null;
        }
        String folded = TextSearch.fold(value.trim());
        return switch (folded) {
            case "bugun", "today" -> today;
            case "yarin", "tomorrow" -> today.plusDays(1);
            case "dun", "yesterday" -> today.minusDays(1);
            default -> {
                try {
                    yield LocalDate.parse(value.trim());
                } catch (DateTimeParseException e) {
                    throw new InvalidInputException("Geçersiz tarih: '" + value.trim()
                            + "'. YYYY-AA-GG biçiminde (ör. " + today.plusDays(1) + ") ya da 'bugün'/'yarın' yazın.");
                }
            }
        };
    }

    /** Zorunlu tarih; biçim {@link #optionalDate(String, LocalDate)} ile aynı. */
    static LocalDate requiredDate(String value, LocalDate today, String name) {
        return optionalDate(requireText(value, name), today);
    }

    /** Enum değeri: kod adı (NEW) ya da Türkçe etiketi (Yeni), büyük/küçük harf ve Türkçe karakter duyarsız. */
    static <E extends Enum<E> & Labeled> E optionalEnum(String value, Class<E> type, String name) {
        if (!TextSearch.hasText(value)) {
            return null;
        }
        String folded = TextSearch.fold(value.trim()).replace(' ', '_');
        for (E constant : type.getEnumConstants()) {
            if (constant.name().toLowerCase(Locale.ROOT).equals(folded)
                    || TextSearch.fold(constant.label()).replace(' ', '_').equals(folded)) {
                return constant;
            }
        }
        String valid = Arrays.stream(type.getEnumConstants())
                .map(c -> c.name() + " (" + c.label() + ")")
                .collect(Collectors.joining(", "));
        throw new InvalidInputException("Geçersiz " + name + ": '" + value.trim() + "'. Geçerli değerler: " + valid);
    }

    /** Liste limiti: boşsa en fazla, aralık dışındaysa 1..{@link McpToolRunner#MAX_ITEMS} aralığına çekilir. */
    static int limit(Integer value) {
        if (value == null) {
            return McpToolRunner.MAX_ITEMS;
        }
        return Math.clamp(value, 1, McpToolRunner.MAX_ITEMS);
    }
}
