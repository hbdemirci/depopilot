package com.depopilot.server.summary;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.simulator.DemoDataService;
import com.depopilot.server.simulator.SimulationClock;
import com.depopilot.server.support.SeededIntegrationTest;
import com.depopilot.server.support.WithJwtUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@WithJwtUser
class DailySummaryApiTest extends SeededIntegrationTest {

    private static final String OPEN = "('NEW','PLANNED','PICKING','PICKED','LOADED','IN_TRANSIT')";

    @Autowired
    private DemoDataService demoData;

    @Autowired
    private DailySummaryService summaries;

    @Autowired
    private SimulationClock clock;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockMvcTester mvc;

    @BeforeEach
    void reset() {
        demoData.reset();
    }

    @Test
    void summaryMatchesDatabase() {
        DailySummary s = summaries.today();

        assertThat(s.date()).isEqualTo(clock.today());
        assertThat(s.openOrders()).isEqualTo(count("status in " + OPEN));
        assertThat(s.openOrdersByStatus()).hasSize(6);
        assertThat(s.dueToday()).isEqualTo(count("status in " + OPEN + " and due_date = ?", clock.today()))
                .isPositive();
        assertThat(s.dueTomorrow())
                .isEqualTo(count("status in " + OPEN + " and due_date = ?", clock.today().plusDays(1)))
                .isPositive();
        assertThat(s.overdueCount()).isEqualTo(6);
        assertThat(s.overdueOrders()).hasSize(6)
                .allSatisfy(o -> assertThat(o.dueDate()).isBefore(clock.today()));
        assertThat(s.lowStockCount()).isEqualTo(8);
        assertThat(s.availableVehicles()).hasSize(7);
        assertThat(s.unavailableVehicleCount()).isEqualTo(1);
    }

    @Test
    void summaryIsExposedOverRest() {
        var json = assertThat(mvc.get().uri("/api/summary/daily")).hasStatusOk().bodyJson();
        json.extractingPath("$.overdueCount").isEqualTo(6);
        json.extractingPath("$.openOrdersByStatus[0].status").isEqualTo("NEW");
        json.extractingPath("$.openOrdersByStatus[0].statusLabel").isEqualTo("Yeni");
    }

    private long count(String where, Object... args) {
        return jdbc.queryForObject("select count(*) from customer_order where " + where, Long.class, args);
    }
}
