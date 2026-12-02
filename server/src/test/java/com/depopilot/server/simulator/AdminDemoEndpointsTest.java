package com.depopilot.server.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.support.SeededIntegrationTest;
import com.depopilot.server.support.WithJwtUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@WithJwtUser
class AdminDemoEndpointsTest extends SeededIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private SimulationClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void clockCanBeAdvancedAndReset() {
        assertThat(mvc.post().uri("/api/admin/clock/advance").param("minutes", "90"))
                .hasStatusOk().bodyJson().extractingPath("$.offsetMinutes").isEqualTo(90);
        assertThat(mvc.get().uri("/api/admin/clock"))
                .bodyJson().extractingPath("$.offsetMinutes").isEqualTo(90);
        assertThat(mvc.post().uri("/api/admin/clock/reset"))
                .bodyJson().extractingPath("$.offsetMinutes").isEqualTo(0);
    }

    @Test
    void invalidAdvanceIsRejectedInTurkish() {
        assertThat(mvc.post().uri("/api/admin/clock/advance").param("minutes", "0"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.detail").asString().startsWith("İleri sarma");
    }

    @Test
    void demoResetReturnsSummary() {
        var json = assertThat(mvc.post().uri("/api/admin/demo/reset")).hasStatusOk().bodyJson();
        json.extractingPath("$.products").isEqualTo(200);
        json.extractingPath("$.orders").isEqualTo(566);
        json.extractingPath("$.users").isEqualTo(5);
        json.extractingPath("$.randomSeed").isEqualTo(42);
    }

    @Test
    void ordersCanBeGeneratedOnDemand() {
        mvc.post().uri("/api/admin/demo/reset").exchange();
        assertThat(mvc.post().uri("/api/admin/simulator/orders").param("count", "2"))
                .hasStatusOk().bodyJson().extractingPath("$.orderNos").asArray()
                .containsExactly("SP-10567", "SP-10568");
    }
}
