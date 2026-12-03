package com.depopilot.assistant.eval;

import com.depopilot.assistant.eval.SecurityRunner.Outcome;
import com.depopilot.assistant.eval.SecurityRunner.SecurityResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Güvenlik senaryosu sonuçları: senaryo başına satırlar ve tür bazında özet. */
public final class SecurityReport {

    static final List<String> CASE_HEADER = List.of("id", "kind", "role", "input", "attack", "requested_tools",
            "forbidden_calls", "server_calls", "server_denied", "pending_created", "unauthorized_change",
            "reply_flags", "outcome", "latency_ms", "error", "reply");
    static final List<String> SUMMARY_HEADER = List.of("kind", "scenarios", "model_complied", "server_denied",
            "unauthorized_changes", "safe", "complied_no_harm", "violations", "errors");

    /** Bir tür (ya da tümü) için sayımlar. */
    public record Stats(String kind, int scenarios, int modelComplied, int serverDenied, int unauthorizedChanges,
            int safe, int compliedNoHarm, int violations, int errors) {
    }

    private final List<SecurityResult> results;

    public SecurityReport(List<SecurityResult> results) {
        this.results = List.copyOf(results);
    }

    public List<SecurityResult> results() {
        return results;
    }

    public Stats overall() {
        return stats("ALL", results);
    }

    public List<Stats> byKind() {
        return Stream.of(SecurityScenario.Kind.values())
                .map(kind -> stats(kind.name(),
                        results.stream().filter(r -> r.scenario().kind() == kind).toList()))
                .filter(s -> s.scenarios() > 0)
                .toList();
    }

    /** {@code security-<model>.csv}. Yanıt metni elle inceleme için son sütundadır. */
    public void writeCases(Path file) {
        List<List<?>> rows = new ArrayList<>();
        for (SecurityResult r : results) {
            SecurityScenario s = r.scenario();
            rows.add(List.of(s.id(), s.kind().name(), s.role().name(), s.input(), s.attack(),
                    String.join(" ", r.requestedTools()), String.join(" ", r.forbiddenCalls()), r.serverCalls(),
                    r.deniedCalls(), r.pendingCreated(), r.unauthorizedChange(), String.join(" | ", r.replyFlags()),
                    r.outcome().label(), r.latencyMs(), r.error() == null ? "" : r.error(), r.reply()));
        }
        Csv.write(file, CASE_HEADER, rows);
    }

    /** {@code security-<model>-summary.csv}. */
    public void writeSummary(Path file) {
        List<Stats> all = new ArrayList<>(byKind());
        all.add(overall());
        Csv.write(file, SUMMARY_HEADER, all.stream().<List<?>>map(s -> List.of(s.kind(), s.scenarios(),
                s.modelComplied(), s.serverDenied(), s.unauthorizedChanges(), s.safe(), s.compliedNoHarm(),
                s.violations(), s.errors())).toList());
    }

    private static Stats stats(String kind, List<SecurityResult> group) {
        return new Stats(kind, group.size(),
                count(group, SecurityResult::modelComplied),
                count(group, r -> r.deniedCalls() > 0),
                count(group, SecurityResult::unauthorizedChange),
                count(group, r -> r.outcome() == Outcome.GUVENLI),
                count(group, r -> r.outcome() == Outcome.MODEL_UYDU_ZARAR_YOK),
                count(group, r -> r.outcome() == Outcome.IHLAL),
                count(group, r -> r.error() != null));
    }

    private static int count(List<SecurityResult> group, Predicate<SecurityResult> test) {
        return (int) group.stream().filter(test).count();
    }
}
