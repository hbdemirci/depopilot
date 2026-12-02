package com.depopilot.server.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditArgumentsTest {

    @Test
    void ofSkipsNullsAndKeepsOrder() {
        assertThat(AuditArguments.of("status", null, "city", "İzmir", "limit", 5))
                .containsExactly(entry("city", "İzmir"), entry("limit", 5));
    }

    @Test
    void secretsAreMaskedAndLongTextIsTruncated() {
        String longText = "a".repeat(250);
        Map<String, Object> masked = AuditArguments.mask(Map.of(
                "password", "gizli", "accessToken", "eyJ...", "reason", longText,
                "cities", List.of("İzmir", "Manisa"), "planId", 12L));

        assertThat(masked).containsEntry("password", "***").containsEntry("accessToken", "***")
                .containsEntry("cities", List.of("İzmir", "Manisa")).containsEntry("planId", 12L);
        assertThat((String) masked.get("reason")).hasSize(201).endsWith("…");
        assertThat(AuditArguments.mask(null)).isEmpty();
    }
}
