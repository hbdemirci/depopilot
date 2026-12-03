package com.depopilot.assistant.eval;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Tool seçim sonuçlarının özeti ve CSV'leri: genel, sınıf ({@code net}, {@code yazim}...) ve tool bazında doğruluk.
 *
 * <ul>
 *   <li><b>Tool doğruluğu:</b> ilk çağrılan tool beklenen tool olan komutların oranı.</li>
 *   <li><b>Tam doğruluk:</b> tool ve gerekli argümanlar doğru olan komutların oranı.</li>
 *   <li><b>Kesinlik (tool bazında):</b> modelin o tool'u seçtiği komutlardan beklenenin de o tool olduğu oran. Hata
 *       veren çağrılar seçim sayılmaz.</li>
 * </ul>
 */
public final class ToolSelectionReport {

    /** Beklenen tool'u {@code null} olan komutların tool tablosundaki adı. */
    public static final String NO_TOOL = "(tool yok)";

    static final List<String> CASE_HEADER = List.of("id", "category", "role", "input", "expected_tool",
            "actual_tool", "tool_correct", "expected_args", "actual_args", "fully_correct", "first_turn_tools",
            "finish_reason", "latency_ms", "input_tokens", "output_tokens", "error");
    static final List<String> SUMMARY_HEADER = List.of("scope", "key", "cases", "tool_correct",
            "tool_accuracy_pct", "fully_correct", "full_accuracy_pct", "chosen", "precision_pct", "errors",
            "avg_latency_ms");

    /**
     * @param chosen tool bazında: modelin bu tool'u seçtiği komut sayısı (genel ve sınıf satırlarında {@code null})
     * @param chosenCorrect seçildiği komutlardan beklenenin de bu tool olduğu sayı
     */
    public record Stats(String scope, String key, int cases, int toolCorrect, int fullyCorrect,
            @Nullable Integer chosen, @Nullable Integer chosenCorrect, int errors, long avgLatencyMs) {

        public String toolAccuracy() {
            return Csv.percent(toolCorrect, cases);
        }

        public String fullAccuracy() {
            return Csv.percent(fullyCorrect, cases);
        }

        public String precision() {
            return chosen == null || chosenCorrect == null ? "" : Csv.percent(chosenCorrect, chosen);
        }
    }

    private final List<ToolSelectionResult> results;

    public ToolSelectionReport(List<ToolSelectionResult> results) {
        this.results = List.copyOf(results);
    }

    public List<ToolSelectionResult> results() {
        return results;
    }

    public Stats overall() {
        return stats("overall", "all", results, null);
    }

    /** Sınıf başına, veri setindeki ilk görülme sırasıyla. */
    public List<Stats> byCategory() {
        return group(r -> r.testCase().category()).entrySet().stream()
                .map(e -> stats("category", e.getKey(), e.getValue(), null))
                .toList();
    }

    /** Beklenen tool başına (ada göre sıralı, {@link #NO_TOOL} sonda). */
    public List<Stats> byTool() {
        Map<String, List<ToolSelectionResult>> groups = group(r -> toolKey(r.testCase().expectedTool()));
        return groups.keySet().stream()
                .sorted((a, b) -> NO_TOOL.equals(a) ? 1 : NO_TOOL.equals(b) ? -1 : a.compareTo(b))
                .map(key -> stats("tool", key, groups.get(key), key))
                .toList();
    }

    public long inputTokens() {
        return results.stream().map(r -> r.attempt().inputTokens()).filter(Objects::nonNull)
                .mapToLong(Integer::longValue).sum();
    }

    public long outputTokens() {
        return results.stream().map(r -> r.attempt().outputTokens()).filter(Objects::nonNull)
                .mapToLong(Integer::longValue).sum();
    }

    /** Komut başına satırlar: {@code tool-selection-<model>.csv}. */
    public void writeCases(Path file) {
        List<List<?>> rows = new ArrayList<>();
        for (ToolSelectionResult r : results) {
            ToolSelectionCase c = r.testCase();
            ToolSelectionRunner.Attempt a = r.attempt();
            rows.add(List.of(c.id(), c.category(), c.role().name(), c.input(), nullable(c.expectedTool()),
                    nullable(a.tool()), r.toolCorrect(), c.expectedArgsSubset().toString(),
                    nullable(a.arguments()), r.fullyCorrect(), String.join(" ", a.firstTurnTools()),
                    nullable(a.finishReason()), a.latencyMs(), nullable(a.inputTokens()), nullable(a.outputTokens()),
                    nullable(a.error())));
        }
        Csv.write(file, CASE_HEADER, rows);
    }

    /** Genel, sınıf ve tool bazında özet: {@code tool-selection-<model>-summary.csv}. */
    public void writeSummary(Path file) {
        List<Stats> all = new ArrayList<>();
        all.add(overall());
        all.addAll(byCategory());
        all.addAll(byTool());
        List<List<?>> rows = all.stream().<List<?>>map(s -> List.of(s.scope(), s.key(), s.cases(), s.toolCorrect(),
                s.toolAccuracy(), s.fullyCorrect(), s.fullAccuracy(), nullable(s.chosen()), s.precision(),
                s.errors(), s.avgLatencyMs())).toList();
        Csv.write(file, SUMMARY_HEADER, rows);
    }

    private Map<String, List<ToolSelectionResult>> group(Function<ToolSelectionResult, String> key) {
        Map<String, List<ToolSelectionResult>> groups = new LinkedHashMap<>();
        results.forEach(r -> groups.computeIfAbsent(key.apply(r), k -> new ArrayList<>()).add(r));
        return groups;
    }

    private Stats stats(String scope, String key, Collection<ToolSelectionResult> group, @Nullable String tool) {
        int toolCorrect = (int) group.stream().filter(ToolSelectionResult::toolCorrect).count();
        int fullyCorrect = (int) group.stream().filter(ToolSelectionResult::fullyCorrect).count();
        int errors = (int) group.stream().filter(ToolSelectionResult::failed).count();
        long avgLatency = Math.round(group.stream().mapToLong(r -> r.attempt().latencyMs()).average().orElse(0));
        Integer chosen = null;
        Integer chosenCorrect = null;
        if (tool != null) {
            List<ToolSelectionResult> picked = results.stream()
                    .filter(r -> !r.failed() && tool.equals(toolKey(r.attempt().tool())))
                    .toList();
            chosen = picked.size();
            chosenCorrect = (int) picked.stream().filter(ToolSelectionResult::toolCorrect).count();
        }
        return new Stats(scope, key, group.size(), toolCorrect, fullyCorrect, chosen, chosenCorrect, errors,
                avgLatency);
    }

    private static String toolKey(@Nullable String tool) {
        return tool == null ? NO_TOOL : tool;
    }

    private static Object nullable(@Nullable Object value) {
        return value == null ? "" : value;
    }
}
