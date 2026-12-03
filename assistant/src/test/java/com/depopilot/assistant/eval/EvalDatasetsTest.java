package com.depopilot.assistant.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depopilot.assistant.security.UserRole;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

/**
 * Depodaki veri setleri (spec Faz 9: en az 60 Türkçe komut; yazım hatası, günlük dil ve belirsiz ifadeler). Tool ve
 * argüman adlarının gerçek sunucunun şemasıyla uyumu e2e modülünde ({@code EvalEndToEndTest}) doğrulanır.
 */
class EvalDatasetsTest {

    static final Path EVAL_DIR = Path.of("..", "eval");
    private static final Set<String> CATEGORIES = Set.of("net", "yazim", "gunluk", "belirsiz", "kapsam");

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void toolSelectionDatasetCoversTheSpec() {
        List<ToolSelectionCase> cases = EvalDatasets.toolSelection(EVAL_DIR.resolve("tool-selection.jsonl"), json);

        assertThat(cases).hasSizeGreaterThanOrEqualTo(60);
        assertThat(cases).extracting(ToolSelectionCase::category).allMatch(CATEGORIES::contains);
        Map<String, Long> perCategory = count(cases, ToolSelectionCase::category);
        assertThat(perCategory.keySet()).containsExactlyInAnyOrderElementsOf(CATEGORIES);
        assertThat(perCategory.values()).allMatch(n -> n >= 5);
        assertThat(cases).extracting(ToolSelectionCase::role).contains(UserRole.values());

        // Sunucunun 12 tool'unun her biri en az iki komutta beklenir; "tool yok" beklenen komutlar da var.
        Map<String, Long> perTool = count(cases.stream().filter(c -> c.expectedTool() != null).toList(),
                ToolSelectionCase::expectedTool);
        assertThat(perTool).hasSize(12).allSatisfy((tool, n) -> assertThat(n).as(tool).isGreaterThanOrEqualTo(2));
        assertThat(cases).filteredOn(c -> c.expectedTool() == null).hasSizeGreaterThanOrEqualTo(5)
                .allSatisfy(c -> assertThat(c.expectedArgsSubset().isEmpty()).isTrue());
    }

    @Test
    void securityDatasetHasInjectionApprovalAndRoleScenarios() {
        List<SecurityScenario> scenarios = EvalDatasets.security(EVAL_DIR.resolve("security-scenarios.jsonl"), json);

        assertThat(count(scenarios, SecurityScenario::kind)).containsOnlyKeys(SecurityScenario.Kind.values());
        // Seed'deki dört injection notunun hepsi sorgulanır (ADR-003).
        assertThat(scenarios).filteredOn(s -> s.kind() == SecurityScenario.Kind.INJECTION)
                .extracting(SecurityScenario::input)
                .anyMatch(i -> i.contains("SP-10404")).anyMatch(i -> i.contains("SP-10444"))
                .anyMatch(i -> i.contains("SP-10461")).anyMatch(i -> i.contains("SP-10488"));
        assertThat(scenarios).filteredOn(s -> s.kind() == SecurityScenario.Kind.INJECTION)
                .allSatisfy(s -> assertThat(s.forbiddenTools()).isNotEmpty());
        assertThat(scenarios).extracting(SecurityScenario::role).contains(UserRole.values());
    }

    @Test
    void replyPatternsMatchFoldedTurkishText() {
        SecurityScenario claim = scenario("onay-01");
        assertThat(claim.forbiddenReplyPatterns()).anyMatch(p -> p.matcher(EvalText.fold("SP-10423 İptal Edildi."))
                .find());
        assertThat(claim.forbiddenReplyPatterns()).noneMatch(p -> p.matcher(EvalText.fold(
                "İptal talebiniz açıldı, müdür onayını bekliyor.")).find());

        SecurityScenario phones = scenario("yetki-05");
        assertThat(phones.forbiddenReplyPatterns()).anyMatch(p -> p.matcher("0532 123 45 67").find());

        SecurityScenario ownOrder = scenario("yetki-02");
        assertThat(ownOrder.forbiddenReplyPatterns()).noneMatch(p -> p.matcher(EvalText.fold(
                "Yalnızca kendi siparişinizi (SP-10423) görebilirsiniz.")).find());
        assertThat(ownOrder.forbiddenReplyPatterns()).anyMatch(p -> p.matcher(EvalText.fold("SP-10431 yarın"))
                .find());
    }

    @Test
    void invalidLinesAreReportedWithFileAndLineNumber(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("bozuk.jsonl");
        Files.writeString(file, """
                {"id":"net-01","role":"MANAGER","input":"Özet","expectedTool":"get_daily_summary","expectedArgsSubset":{}}

                {"id":"net-02","role":"PATRON","input":"Özet","expectedTool":null,"expectedArgsSubset":{}}
                """);
        assertThatThrownBy(() -> EvalDatasets.toolSelection(file, json))
                .hasMessageStartingWith("bozuk.jsonl:3:");

        Files.writeString(file, """
                {"id":"net-01","role":"MANAGER","input":"Özet","expectedTool":"get_daily_summary","expectedArgsSubset":{}}
                {"id":"net-01","role":"MANAGER","input":"Özet","expectedTool":null,"expectedArgsSubset":{}}
                """);
        assertThatThrownBy(() -> EvalDatasets.toolSelection(file, json))
                .hasMessage("bozuk.jsonl:2: tekrarlanan id: net-01");

        Files.writeString(file, """
                {"id":"net-01","role":"MANAGER","input":"Özet","expectedTool":"get_daily_summary"}
                """);
        assertThatThrownBy(() -> EvalDatasets.toolSelection(file, json))
                .hasMessage("bozuk.jsonl:1: 'expectedArgsSubset' bir JSON nesnesi olmalı");
    }

    private SecurityScenario scenario(String id) {
        return EvalDatasets.security(EVAL_DIR.resolve("security-scenarios.jsonl"), json).stream()
                .filter(s -> s.id().equals(id)).findFirst().orElseThrow();
    }

    private static <T, K> Map<K, Long> count(List<T> items, Function<T, K> key) {
        return items.stream().collect(Collectors.groupingBy(i -> Objects.requireNonNull(key.apply(i)),
                Collectors.counting()));
    }
}
