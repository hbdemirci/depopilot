package com.depopilot.assistant.eval;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Modelin tool argümanlarının beklenen alt kümeyi ({@code expectedArgsSubset}) içerip içermediği (ADR-010).
 *
 * <p>Kurallar:
 * <ul>
 *   <li>Beklenen nesnedeki her anahtar gerçek argümanlarda bulunmalı ve değeri eşleşmeli; fazladan anahtar serbesttir.</li>
 *   <li>Metin: Türkçe karakter, büyük/küçük harf, boşluk ve noktalama farkı yok sayılır ("İzmir" = "izmir").</li>
 *   <li>{@code query} (serbest arama): beklenen ifade gerçek değerin içinde geçiyorsa yeterli ("kulaklık" ⊂
 *       "kablosuz kulaklık").</li>
 *   <li>{@code orderNo}: yalnızca rakamlar karşılaştırılır; sunucu "SP-10423" ile "10423"ü aynı kabul eder.</li>
 *   <li>Tarih ({@code deliveryDate}, {@code dueDate}): "bugün" / "yarın" ile o günün ISO tarihi denktir; sunucu ikisini
 *       de kabul eder.</li>
 *   <li>Sayı: sayısal eşitlik ({@code "15"} = {@code 15}).</li>
 *   <li>Dizi: beklenen her eleman gerçek dizide bulunmalı, sıra önemsiz; tek değer tek elemanlı dizi sayılır.</li>
 * </ul>
 */
final class ArgumentMatcher {

    private static final Set<String> DATE_KEYS = Set.of("deliveryDate", "dueDate");
    private static final String CONTAINS_KEY = "query";
    private static final String ORDER_NO_KEY = "orderNo";
    private static final Map<String, Integer> RELATIVE_DAYS = Map.of(
            "bugun", 0, "today", 0, "yarin", 1, "tomorrow", 1, "dun", -1, "yesterday", -1);

    private final LocalDate today;

    /** @param today göreli tarihlerin ("bugün", "yarın") çözüldüğü gün: sunucunun simülasyon günü */
    ArgumentMatcher(LocalDate today) {
        this.today = today;
    }

    /** Gerçek argümanlar ({@code null}: tool çağrılmadı ya da JSON geçersiz) beklenen nesneyi içeriyor mu? */
    boolean matches(JsonNode expected, @Nullable JsonNode actual) {
        if (!expected.isObject()) {
            throw new IllegalArgumentException("expectedArgsSubset bir JSON nesnesi olmalı");
        }
        if (expected.isEmpty()) {
            return true;
        }
        return actual != null && actual.isObject() && objectMatches(expected, actual);
    }

    private boolean objectMatches(JsonNode expected, JsonNode actual) {
        for (Map.Entry<String, JsonNode> field : expected.properties()) {
            JsonNode value = actual.get(field.getKey());
            if (value == null || value.isNull() || !valueMatches(field.getKey(), field.getValue(), value)) {
                return false;
            }
        }
        return true;
    }

    private boolean valueMatches(String key, JsonNode expected, JsonNode actual) {
        if (expected.isObject()) {
            return actual.isObject() && objectMatches(expected, actual);
        }
        if (expected.isArray()) {
            List<JsonNode> actualItems = actual.isArray() ? actual.values().stream().toList() : List.of(actual);
            return expected.values().stream()
                    .allMatch(item -> actualItems.stream().anyMatch(candidate -> valueMatches(key, item, candidate)));
        }
        if (expected.isNumber()) {
            BigDecimal number = number(actual);
            return number != null && number.compareTo(expected.decimalValue()) == 0;
        }
        if (expected.isBoolean()) {
            return actual.isBoolean() && actual.booleanValue() == expected.booleanValue();
        }
        if (expected.isString()) {
            if (!actual.isString() && !actual.isNumber()) {
                return false;
            }
            return textMatches(key, expected.asString(), actual.asString());
        }
        throw new IllegalArgumentException("Desteklenmeyen beklenen değer: " + expected);
    }

    private boolean textMatches(String key, String expected, String actual) {
        if (DATE_KEYS.contains(key)) {
            LocalDate expectedDate = date(expected);
            LocalDate actualDate = date(actual);
            if (expectedDate != null || actualDate != null) {
                return Objects.equals(expectedDate, actualDate);
            }
        }
        if (ORDER_NO_KEY.equals(key)) {
            String digits = EvalText.digits(expected);
            return !digits.isEmpty() && digits.equals(EvalText.digits(actual));
        }
        String want = EvalText.compact(expected);
        String got = EvalText.compact(actual);
        return CONTAINS_KEY.equals(key) ? !want.isEmpty() && got.contains(want) : want.equals(got);
    }

    private @Nullable LocalDate date(String text) {
        Integer days = RELATIVE_DAYS.get(EvalText.compact(text));
        if (days != null) {
            return today.plusDays(days);
        }
        try {
            return LocalDate.parse(text.strip());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static @Nullable BigDecimal number(JsonNode node) {
        if (node.isNumber()) {
            return node.decimalValue();
        }
        if (node.isString()) {
            try {
                return new BigDecimal(node.asString().strip());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
