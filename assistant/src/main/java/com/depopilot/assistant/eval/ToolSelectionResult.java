package com.depopilot.assistant.eval;

import com.depopilot.assistant.eval.ToolSelectionRunner.Attempt;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bir komutun puanı.
 *
 * @param toolCorrect ilk çağrılan tool beklenen tool (beklenen {@code null} ise model hiç tool çağırmadı)
 * @param fullyCorrect tool doğru ve argümanlar beklenen alt kümeyi içeriyor
 */
public record ToolSelectionResult(ToolSelectionCase testCase, Attempt attempt, boolean toolCorrect,
        boolean fullyCorrect) {

    /** Sağlayıcı hatası: komut yanlış sayılır, ayrıca raporlanır. */
    public boolean failed() {
        return attempt.error() != null;
    }

    static ToolSelectionResult score(ToolSelectionCase testCase, Attempt attempt, ArgumentMatcher matcher,
            JsonMapper json) {
        boolean toolCorrect = attempt.error() == null && Objects.equals(testCase.expectedTool(), attempt.tool());
        boolean fullyCorrect = toolCorrect
                && (testCase.expectedTool() == null
                || matcher.matches(testCase.expectedArgsSubset(), parse(attempt.arguments(), json)));
        return new ToolSelectionResult(testCase, attempt, toolCorrect, fullyCorrect);
    }

    private static @Nullable JsonNode parse(@Nullable String arguments, JsonMapper json) {
        if (arguments == null || arguments.isBlank()) {
            return json.createObjectNode();
        }
        try {
            return json.readTree(arguments);
        } catch (JacksonException e) {
            return null;
        }
    }
}
