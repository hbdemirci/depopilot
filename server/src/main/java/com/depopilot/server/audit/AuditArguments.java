package com.depopilot.server.audit;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Audit'e yazılacak argümanların maskelenmesi: gizli olabilecek anahtarlar ({@code password}, {@code token},
 * {@code secret}, {@code authorization}) {@value #MASK} olur, uzun metinler {@value #MAX_TEXT} karaktere kısaltılır,
 * boş değerler yazılmaz.
 */
public final class AuditArguments {

    static final String MASK = "***";
    static final int MAX_TEXT = 200;
    private static final List<String> SECRET_KEYS = List.of("password", "sifre", "token", "secret", "authorization");

    private AuditArguments() {
    }

    /** {@code of("query", query, "limit", limit)}: null değerler atlanır, sıra korunur. */
    public static Map<String, Object> of(Object... keysAndValues) {
        if (keysAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("Anahtar/değer çiftleri bekleniyor");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            if (keysAndValues[i + 1] != null) {
                map.put((String) keysAndValues[i], keysAndValues[i + 1]);
            }
        }
        return map;
    }

    static Map<String, Object> mask(Map<String, ?> arguments) {
        Map<String, Object> masked = new LinkedHashMap<>();
        if (arguments == null) {
            return masked;
        }
        arguments.forEach((key, value) -> {
            if (value == null) {
                return;
            }
            masked.put(key, isSecret(key) ? MASK : maskValue(value));
        });
        return masked;
    }

    private static boolean isSecret(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return SECRET_KEYS.stream().anyMatch(lower::contains);
    }

    private static Object maskValue(Object value) {
        if (value instanceof CharSequence text) {
            return truncate(text.toString());
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof Collection<?> items) {
            return items.stream().map(AuditArguments::maskValue).toList();
        }
        return truncate(String.valueOf(value));
    }

    private static String truncate(String text) {
        return text.length() <= MAX_TEXT ? text : text.substring(0, MAX_TEXT) + "…";
    }
}
