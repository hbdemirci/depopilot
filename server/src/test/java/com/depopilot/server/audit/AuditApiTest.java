package com.depopilot.server.audit;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.security.Role;
import com.depopilot.server.support.IntegrationTest;
import com.depopilot.server.support.WithJwtUser;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** Audit kaydı yazma ve müdürün listeleme/filtreleme uç noktası. */
@WithJwtUser(value = Role.MANAGER, username = AuditApiTest.USER)
class AuditApiTest extends IntegrationTest {

    static final String USER = "audit-api-test";

    @Autowired
    private AuditService audit;

    @Autowired
    private MockMvcTester mvc;

    @Test
    void entriesAreRecordedForTheCurrentUserAndFilterable() {
        audit.record(AuditChannel.MCP, "find_product", Map.of("query", "kulaklık"), null, Duration.ofMillis(12));
        audit.record(AuditChannel.MCP, "list_low_stock", Map.of("password", "gizli"), "Bu işlem için yetkiniz yok.",
                Duration.ofMillis(3));

        var all = assertThat(mvc.get().uri("/api/audit").param("username", USER)).hasStatusOk().bodyJson();
        all.extractingPath("$.totalItems").isEqualTo(2);
        // En yeni önce
        all.extractingPath("$.items[0].action").isEqualTo("list_low_stock");
        all.extractingPath("$.items[0].success").isEqualTo(false);
        all.extractingPath("$.items[0].errorMessage").isEqualTo("Bu işlem için yetkiniz yok.");
        all.extractingPath("$.items[0].arguments.password").isEqualTo("***");
        all.extractingPath("$.items[1].role").isEqualTo("MANAGER");
        all.extractingPath("$.items[1].roleLabel").isEqualTo("Depo müdürü");
        all.extractingPath("$.items[1].channel").isEqualTo("MCP");
        all.extractingPath("$.items[1].arguments.query").isEqualTo("kulaklık");
        all.extractingPath("$.items[1].durationMs").isEqualTo(12);

        assertThat(mvc.get().uri("/api/audit").param("username", USER).param("success", "false"))
                .hasStatusOk().bodyJson().extractingPath("$.items[*].action").asArray()
                .containsExactly("list_low_stock");
        assertThat(mvc.get().uri("/api/audit").param("username", USER).param("action", "find_product"))
                .hasStatusOk().bodyJson().extractingPath("$.totalItems").isEqualTo(1);
    }
}
