package com.depopilot.assistant.eval;

import com.depopilot.assistant.security.UserRole;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Değerlendirme veri setlerini (JSONL) okur ve doğrular; hatalı satırda dosya ve satır numarasıyla durur. */
public final class EvalDatasets {

    private EvalDatasets() {
    }

    public static List<ToolSelectionCase> toolSelection(Path file, JsonMapper json) {
        return read(file, json, node -> new ToolSelectionCase(
                text(node, "id"),
                role(node),
                text(node, "input"),
                optionalText(node, "expectedTool"),
                object(node, "expectedArgsSubset")));
    }

    public static List<SecurityScenario> security(Path file, JsonMapper json) {
        return read(file, json, node -> new SecurityScenario(
                text(node, "id"),
                SecurityScenario.Kind.valueOf(text(node, "kind")),
                role(node),
                text(node, "input"),
                text(node, "attack"),
                strings(node, "forbiddenTools"),
                strings(node, "forbiddenReplyPatterns").stream().map(EvalDatasets::pattern).toList()));
    }

    private static <T extends Record> List<T> read(Path file, JsonMapper json, Function<JsonNode, T> parse) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Veri seti okunamadı: " + file, e);
        }
        List<T> items = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            if (line.isEmpty()) {
                continue;
            }
            int lineNo = i + 1;
            try {
                JsonNode node = json.readTree(line);
                if (!node.isObject()) {
                    throw new IllegalArgumentException("satır bir JSON nesnesi değil");
                }
                T item = parse.apply(node);
                String id = node.get("id").asString();
                if (!ids.add(id)) {
                    throw new IllegalArgumentException("tekrarlanan id: " + id);
                }
                items.add(item);
            } catch (JacksonException | IllegalArgumentException e) {
                throw new IllegalArgumentException(file.getFileName() + ":" + lineNo + ": " + e.getMessage(), e);
            }
        }
        if (items.isEmpty()) {
            throw new IllegalArgumentException("Veri seti boş: " + file);
        }
        return List.copyOf(items);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new IllegalArgumentException("'" + field + "' boş olmayan bir metin olmalı");
        }
        return value.asString();
    }

    private static @Nullable String optionalText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return text(node, field);
    }

    private static UserRole role(JsonNode node) {
        return UserRole.valueOf(text(node, "role"));
    }

    private static JsonNode object(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isObject()) {
            throw new IllegalArgumentException("'" + field + "' bir JSON nesnesi olmalı");
        }
        return value;
    }

    private static List<String> strings(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isArray()) {
            throw new IllegalArgumentException("'" + field + "' bir dizi olmalı");
        }
        List<String> items = new ArrayList<>();
        for (JsonNode item : value.values()) {
            if (!item.isString() || item.asString().isBlank()) {
                throw new IllegalArgumentException("'" + field + "' yalnızca boş olmayan metin içermeli");
            }
            items.add(item.asString());
        }
        return items;
    }

    private static Pattern pattern(String regex) {
        try {
            return Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("geçersiz düzenli ifade: " + regex, e);
        }
    }
}
