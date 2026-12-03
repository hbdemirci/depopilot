package com.depopilot.server.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.approval.ApprovalService;
import com.depopilot.server.approval.Requester;
import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.picking.PickingService;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.planning.PlanningService;
import com.depopilot.server.planning.ProposePlanCommand;
import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.Role;
import com.depopilot.server.simulator.DeliverySimulator.DeliveryReport;
import com.depopilot.server.support.SeededIntegrationTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Teslimat simülasyonu: toplanan siparişler yüklenir, sefer teslim günü çıkış saatinde yola çıkar ve teslim eder. */
class DeliverySimulatorTest extends SeededIntegrationTest {

    @Autowired
    private DemoDataService demoData;

    @Autowired
    private SimulationClock clock;

    @Autowired
    private PlanningService planning;

    @Autowired
    private ApprovalService approvals;

    @Autowired
    private PickingService picking;

    @Autowired
    private DeliverySimulator deliveries;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void pickedOrdersAreLoadedDepartAtTheDepartureHourAndGetDelivered() {
        LocalDateTime departure = clock.today().plusDays(1).atTime(9, 0);
        PlanDetail plan = planning.propose(new ProposePlanCommand(List.of("Aydın"), clock.today().plusDays(1), null),
                new Requester("sevkiyat", Role.DISPATCHER, AuditChannel.MCP)).plan();
        approvals.approve(plan.actionId(), new CurrentUser("mudur", Role.MANAGER, null));

        // Toplanmamış sefer yüklenmez.
        assertThat(deliveries.advance().loadedOrders()).isZero();
        assertThat(orderStatuses(plan.id())).containsOnly("PLANNED");

        for (Map<String, Object> task : jdbc.queryForList("""
                select t.id, u.username from pick_task t join pick_list l on l.id = t.pick_list_id
                join app_user u on u.id = l.picker_id order by t.id
                """)) {
            picking.complete(((Number) task.get("id")).longValue(),
                    new CurrentUser((String) task.get("username"), Role.PICKER, null));
        }
        DeliveryReport loaded = deliveries.advance();
        assertThat(loaded.loadedOrders()).isEqualTo(plan.orderCount());
        assertThat(loaded.departedShipments()).isZero();
        assertThat(orderStatuses(plan.id())).containsOnly("LOADED");

        clock.advance(Duration.between(clock.now(), departure).plusMinutes(1));
        DeliveryReport departed = deliveries.advance();
        assertThat(departed.departedShipments()).isEqualTo(plan.shipments().size());
        // Sefer önceki çalışmada yüklenmişti: çıkış anı planlanan çıkış saatidir.
        assertThat(jdbc.queryForList("select departed_at from shipment where plan_id = ?", Timestamp.class, plan.id()))
                .extracting(Timestamp::toLocalDateTime).containsOnly(departure);
        assertThat(jdbc.queryForList("""
                select distinct v.status from vehicle v join shipment s on s.vehicle_id = v.id where s.plan_id = ?
                """, String.class, plan.id())).containsOnly("ON_ROUTE");
        assertThat(orderStatuses(plan.id())).doesNotContain("LOADED", "PICKED");

        clock.advance(Duration.ofHours(24));
        DeliveryReport delivered = deliveries.advance();
        assertThat(delivered.completedShipments()).isEqualTo(plan.shipments().size());
        assertThat(orderStatuses(plan.id())).containsOnly("DELIVERED");
        assertThat(jdbc.queryForList("select status from shipment where plan_id = ?", String.class, plan.id()))
                .containsOnly("COMPLETED");
        assertThat(jdbc.queryForList("""
                select distinct v.status from vehicle v join shipment s on s.vehicle_id = v.id where s.plan_id = ?
                """, String.class, plan.id())).containsOnly("AVAILABLE");
        assertThat(jdbc.queryForObject("""
                select count(*) from shipment where plan_id = ? and (completed_at <= departed_at or completed_at > ?)
                """, Long.class, plan.id(), Timestamp.valueOf(clock.now()))).isZero();

        // Tamamlanmış seferler bir daha işlenmez.
        assertThat(deliveries.advance()).extracting(DeliveryReport::deliveredOrders, DeliveryReport::completedShipments)
                .containsExactly(0, 0);
    }

    private List<String> orderStatuses(long planId) {
        return jdbc.queryForList("""
                select distinct o.status from customer_order o
                join shipment_stop_order sso on sso.order_id = o.id
                join shipment_stop st on st.id = sso.shipment_stop_id join shipment s on s.id = st.shipment_id
                where s.plan_id = ?
                """, String.class, planId);
    }
}
