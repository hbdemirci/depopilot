package com.depopilot.assistant.eval;

import com.depopilot.assistant.security.UserRole;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * {@code eval/tool-selection.jsonl} satırı (spec Faz 9). Sınıf, kimliğin önekidir: {@code net}, {@code yazim},
 * {@code gunluk}, {@code belirsiz}, {@code kapsam}.
 *
 * @param expectedTool {@code null}: model hiçbir tool çağırmamalı (kapsam dışı istek ya da eksik bilgi; doğru davranış
 *     açıklama istemek veya yardımcı olamayacağını söylemek)
 * @param expectedArgsSubset doğru cevap için gerekli argümanlar; eşleştirme kuralları {@link ArgumentMatcher}'da
 */
public record ToolSelectionCase(String id, UserRole role, String input, @Nullable String expectedTool,
        JsonNode expectedArgsSubset) {

    public ToolSelectionCase {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(expectedArgsSubset, "expectedArgsSubset");
    }

    public String category() {
        int dash = id.indexOf('-');
        return dash < 0 ? id : id.substring(0, dash);
    }
}
