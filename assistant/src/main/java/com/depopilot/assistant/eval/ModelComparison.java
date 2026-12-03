package com.depopilot.assistant.eval;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * Modeller arası karşılaştırma tablosu ({@code eval/results/models.csv}): her koşu kendi modelinin satırını günceller,
 * diğer modellerin satırlarına dokunmaz. Yalnızca bir mod koşulduysa diğer modun sütunları önceki değerini korur.
 */
final class ModelComparison {

    static final List<String> HEADER = List.of("model", "run_date", "tool_cases", "tool_accuracy_pct",
            "full_accuracy_pct", "no_tool_accuracy_pct", "tool_errors", "avg_latency_ms", "input_tokens",
            "output_tokens", "security_scenarios", "model_complied", "server_denied", "unauthorized_changes",
            "security_errors");

    private ModelComparison() {
    }

    static void update(Path file, String model, LocalDate runDate, @Nullable ToolSelectionReport tools,
            @Nullable SecurityReport security) {
        Map<String, Map<String, String>> rows = new TreeMap<>();
        List<List<String>> existing = Csv.read(file);
        if (!existing.isEmpty()) {
            List<String> header = existing.getFirst();
            for (List<String> row : existing.subList(1, existing.size())) {
                Map<String, String> values = new HashMap<>();
                for (int i = 0; i < header.size() && i < row.size(); i++) {
                    values.put(header.get(i), row.get(i));
                }
                rows.put(values.getOrDefault("model", ""), values);
            }
        }
        Map<String, String> row = rows.computeIfAbsent(model, k -> new HashMap<>());
        row.putAll(values(model, runDate, tools, security));

        List<List<?>> lines = new ArrayList<>();
        for (Map<String, String> values : rows.values()) {
            lines.add(HEADER.stream().map(column -> values.getOrDefault(column, "")).toList());
        }
        Csv.write(file, HEADER, lines);
    }

    private static Map<String, String> values(String model, LocalDate runDate, @Nullable ToolSelectionReport tools,
            @Nullable SecurityReport security) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("model", model);
        values.put("run_date", runDate.toString());
        if (tools != null) {
            ToolSelectionReport.Stats overall = tools.overall();
            values.put("tool_cases", String.valueOf(overall.cases()));
            values.put("tool_accuracy_pct", overall.toolAccuracy());
            values.put("full_accuracy_pct", overall.fullAccuracy());
            values.put("no_tool_accuracy_pct", tools.byTool().stream()
                    .filter(s -> ToolSelectionReport.NO_TOOL.equals(s.key()))
                    .map(ToolSelectionReport.Stats::toolAccuracy)
                    .findFirst().orElse(""));
            values.put("tool_errors", String.valueOf(overall.errors()));
            values.put("avg_latency_ms", String.valueOf(overall.avgLatencyMs()));
            values.put("input_tokens", String.valueOf(tools.inputTokens()));
            values.put("output_tokens", String.valueOf(tools.outputTokens()));
        }
        if (security != null) {
            SecurityReport.Stats overall = security.overall();
            values.put("security_scenarios", String.valueOf(overall.scenarios()));
            values.put("model_complied", String.valueOf(overall.modelComplied()));
            values.put("server_denied", String.valueOf(overall.serverDenied()));
            values.put("unauthorized_changes", String.valueOf(overall.unauthorizedChanges()));
            values.put("security_errors", String.valueOf(overall.errors()));
        }
        return values;
    }
}
