package com.depopilot.server.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.common.ConflictException;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.order.OrderCancellationService;
import com.depopilot.server.picking.PickingService;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.planning.PlanningService;
import com.depopilot.server.planning.ProposePlanCommand;
import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.Role;
import com.depopilot.server.simulator.DemoDataService;
import com.depopilot.server.simulator.SimulationClock;
import com.depopilot.server.simulator.seed.SeedGenerator;
import com.depopilot.server.support.SeededIntegrationTest;
import com.depopilot.server.support.WithJwtUser;
import com.depopilot.server.warehouse.StockAdjustmentService;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Onay akışı (spec 10) demo verisi üzerinde: REST ile onay/red, etkiler, süre dolumu, bayat plan, geri alma, stok
 * düzeltme ve toplanmış siparişin iptali. İstekler müdür ({@code test-mudur}) olarak yapılır.
 */
@WithJwtUser
class ApprovalFlowTest extends SeededIntegrationTest {

    private static final Requester DISPATCHER = new Requester("sevkiyat", Role.DISPATCHER, AuditChannel.MCP);
    private static final CurrentUser MANAGER = new CurrentUser("test-mudur", Role.MANAGER, null);

    @Autowired
    private DemoDataService demoData;

    @Autowired
    private SimulationClock clock;

    @Autowired
    private PlanningService planning;

    @Autowired
    private ApprovalService approvals;

    @Autowired
    private StockAdjustmentService adjustments;

    @Autowired
    private OrderCancellationService cancellations;

    @Autowired
    private PickingService picking;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockMvcTester mvc;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void approvingAPlanPlansItsOrdersAndCreatesPickLists() {
        PlanDetail plan = proposeAydin();
        var pending = assertThat(mvc.get().uri("/api/approvals").param("status", "PENDING")).hasStatusOk().bodyJson();
        pending.extractingPath("$.items[0].id").isEqualTo(plan.actionId().intValue());
        pending.extractingPath("$.items[0].type").isEqualTo("APPROVE_PLAN");
        pending.extractingPath("$.items[0].requestedBy").isEqualTo("sevkiyat");
        pending.extractingPath("$.items[0].requestedVia").isEqualTo("MCP");
        pending.extractingPath("$.items[0].summary").asString().startsWith("Sevkiyat planı #" + plan.id() + " — Aydın");

        var approved = assertThat(mvc.post().uri("/api/approvals/{id}/approve", plan.actionId()))
                .hasStatusOk().bodyJson();
        approved.extractingPath("$.status").isEqualTo("APPROVED");
        approved.extractingPath("$.decidedBy").isEqualTo("test-mudur");
        approved.extractingPath("$.decisionNote").asString()
                .startsWith("Plan #" + plan.id() + " onaylandı: " + plan.orderCount() + " sipariş");

        assertThat(jdbc.queryForMap("select status, approved_by from shipment_plan where id = ?", plan.id()))
                .containsEntry("status", "APPROVED").containsEntry("approved_by", "test-mudur");
        assertThat(orderStatuses(plan.id())).containsOnly("PLANNED");
        // Sefer başına bir liste; her kalem tam miktarıyla görevlere ayrılmış, görevler 1..n sıralı.
        assertThat(count("select count(*) from pick_list l join shipment s on s.id = l.shipment_id where s.plan_id = ?",
                plan.id())).isEqualTo(plan.shipments().size());
        assertThat(count("""
                select count(*) from order_line ol
                join shipment_stop_order sso on sso.order_id = ol.order_id
                join shipment_stop st on st.id = sso.shipment_stop_id join shipment s on s.id = st.shipment_id
                where s.plan_id = ? and ol.quantity <> (select coalesce(sum(t.quantity), 0) from pick_task t
                                                       where t.order_line_id = ol.id)
                """, plan.id())).isZero();
        assertThat(count("""
                select count(*) from pick_list l join shipment s on s.id = l.shipment_id
                where s.plan_id = ? and (select max(t.sequence) from pick_task t where t.pick_list_id = l.id)
                                        <> (select count(*) from pick_task t where t.pick_list_id = l.id)
                """, plan.id())).isZero();
        assertThat(jdbc.queryForList("""
                select distinct u.username from pick_list l join app_user u on u.id = l.picker_id
                join shipment s on s.id = l.shipment_id where s.plan_id = ?
                """, String.class, plan.id())).isSubsetOf("toplayici1", "toplayici2").isNotEmpty();

        assertThat(jdbc.queryForMap("""
                select channel, success, arguments::text as arguments from audit_log
                where username = 'test-mudur' and action = 'POST /api/approvals/{id}/approve' order by id desc limit 1
                """)).containsEntry("channel", "REST").containsEntry("success", true)
                .containsEntry("arguments", "{\"id\": " + plan.actionId() + "}");

        assertThat(mvc.post().uri("/api/approvals/{id}/approve", plan.actionId()))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.detail")
                .isEqualTo("Talep #" + plan.actionId() + " zaten karara bağlanmış: Onaylandı.");
    }

    @Test
    void rejectingClosesThePlanWithoutSideEffects() {
        PlanDetail plan = proposeAydin();
        assertThat(mvc.post().uri("/api/approvals/{id}/reject", plan.actionId())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \" \"}"))
                .hasStatus(HttpStatus.BAD_REQUEST);

        var rejected = assertThat(mvc.post().uri("/api/approvals/{id}/reject", plan.actionId())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \"Araç arızalı\"}"))
                .hasStatusOk().bodyJson();
        rejected.extractingPath("$.status").isEqualTo("REJECTED");
        rejected.extractingPath("$.decisionNote").isEqualTo("Araç arızalı");

        assertThat(planStatus(plan.id())).isEqualTo("REJECTED");
        assertThat(orderStatuses(plan.id())).containsOnly("NEW");
        assertThat(count("select count(*) from pick_list")).isZero();
        assertThat(mvc.get().uri("/api/approvals/{id}", 999_999)).hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.detail").isEqualTo("Onay talebi bulunamadı: 999999");
    }

    @Test
    void requestsExpireAfterTheTtl() {
        PlanDetail plan = proposeAydin();
        clock.advance(Duration.ofHours(25));

        assertThat(mvc.post().uri("/api/approvals/{id}/approve", plan.actionId()))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.detail")
                .isEqualTo("Talep #" + plan.actionId() + " onaylanamaz: 24 saat içinde karar verilmediği için süresi doldu.");
        assertThat(actionStatus(plan.actionId())).isEqualTo("EXPIRED");
        assertThat(planStatus(plan.id())).isEqualTo("EXPIRED");
        assertThat(orderStatuses(plan.id())).containsOnly("NEW");

        // Zamanlanmış iş: süresi dolan bekleyen talepleri kapatır.
        PlanDetail later = proposeAydin();
        assertThat(approvals.expireOverdue()).isEmpty();
        clock.advance(Duration.ofHours(24));
        assertThat(approvals.expireOverdue()).containsExactly(later.actionId());
        assertThat(planStatus(later.id())).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("select decision_note from pending_action where id = ?", String.class,
                later.actionId())).isEqualTo("24 saat içinde karar verilmediği için süresi doldu.");
    }

    @Test
    void stalePlansAreRejectedWithConflictAndStayPending() {
        PlanDetail first = proposeAydin();
        PlanDetail second = proposeAydin();
        approvals.approve(first.actionId(), MANAGER);

        assertThatThrownBy(() -> approvals.approve(second.actionId(), MANAGER))
                .isInstanceOf(ConflictException.class)
                .hasMessageStartingWith("Plan #" + second.id() + " güncel değil: ")
                .hasMessageEndingWith("artık 'Yeni' durumda değil. Planı reddedip yeniden önerin.");
        assertThat(actionStatus(second.actionId())).isEqualTo("PENDING");
        assertThat(planStatus(second.id())).isEqualTo("PROPOSED");
    }

    @Test
    void approvalIsRolledBackWhenNoPickerIsActive() {
        PlanDetail plan = proposeAydin();
        jdbc.update("update app_user set active = false where role = 'PICKER'");

        assertThat(mvc.post().uri("/api/approvals/{id}/approve", plan.actionId()))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.detail")
                .isEqualTo("Plan onaylanamadı: toplama listelerini atayacak aktif toplayıcı yok.");
        assertThat(actionStatus(plan.actionId())).isEqualTo("PENDING");
        assertThat(planStatus(plan.id())).isEqualTo("PROPOSED");
        assertThat(orderStatuses(plan.id())).containsOnly("NEW");
        assertThat(jdbc.queryForObject("""
                select success from audit_log where action = 'POST /api/approvals/{id}/approve'
                order by id desc limit 1
                """, Boolean.class)).isFalse();
    }

    @Test
    void stockAdjustmentIsAppliedOnlyAfterApproval() {
        Map<String, Object> stock = jdbc.queryForMap("""
                select p.sku, s.quantity from stock s join product p on p.id = s.product_id
                join location l on l.id = s.location_id where l.code = ? order by p.sku limit 1
                """, SeedGenerator.DEMO_LOCATION_CODE);
        String sku = (String) stock.get("sku");
        int before = (Integer) stock.get("quantity");

        assertThatThrownBy(() -> adjustments.request(sku, SeedGenerator.DEMO_LOCATION_CODE, -(before + 1), "Sayım",
                DISPATCHER)).isInstanceOf(InvalidInputException.class).hasMessageEndingWith("düşülemez.");
        assertThatThrownBy(() -> adjustments.request(sku, "Z-99-9", 1, "Sayım", DISPATCHER))
                .isInstanceOf(NotFoundException.class).hasMessage("Lokasyon bulunamadı: Z-99-9");

        PendingAction action = adjustments.request(sku.toLowerCase(), "b-07-2", -1, "Hasarlı ürün", DISPATCHER)
                .action();
        assertThat(action.getSummary()).isEqualTo("Stok düzeltme: %s %s, B-07-2 lokasyonu, -1 adet (talep anında %d adet)."
                .formatted(sku, productName(sku), before)).doesNotContain("Hasarlı");
        assertThat(quantity(sku)).isEqualTo(before);

        assertThat(mvc.post().uri("/api/approvals/{id}/approve", action.getId())).hasStatusOk()
                .bodyJson().extractingPath("$.decisionNote")
                .isEqualTo("Stok güncellendi: B-07-2 / %s %d → %d adet.".formatted(sku, before, before - 1));
        assertThat(quantity(sku)).isEqualTo(before - 1);
        assertThat(jdbc.queryForMap("""
                select m.delta, m.reason, m.created_by from stock_movement m where m.reference_id = ?
                """, "PA-" + action.getId())).containsEntry("delta", -1).containsEntry("reason", "ADJUSTMENT")
                .containsEntry("created_by", "test-mudur");
    }

    @Test
    void cancellingAPartlyPickedOrderReturnsPickedItemsAndCancelsOpenTasks() {
        PlanDetail plan = proposeAydin();
        approvals.approve(plan.actionId(), MANAGER);
        Map<String, Object> target = jdbc.queryForMap("""
                select o.order_no, u.username, min(t.id) as task_id from pick_task t
                join pick_list l on l.id = t.pick_list_id join app_user u on u.id = l.picker_id
                join order_line ol on ol.id = t.order_line_id join customer_order o on o.id = ol.order_id
                join shipment s on s.id = l.shipment_id where s.plan_id = ?
                group by o.id, o.order_no, u.username having count(*) >= 2 order by o.id limit 1
                """, plan.id());
        String orderNo = (String) target.get("order_no");
        long taskId = ((Number) target.get("task_id")).longValue();
        Map<String, Object> task = jdbc.queryForMap("""
                select t.quantity, t.location_id, ol.product_id from pick_task t
                join order_line ol on ol.id = t.order_line_id where t.id = ?
                """, taskId);
        int onShelf = shelf(task);

        picking.complete(taskId, new CurrentUser((String) target.get("username"), Role.PICKER, null));
        assertThat(orderStatus(orderNo)).isEqualTo("PICKING");
        assertThat(shelf(task)).isEqualTo(onShelf - (Integer) task.get("quantity"));

        var request = cancellations.request(orderNo, "Müşteri vazgeçti", MANAGER,
                new Requester("test-mudur", Role.MANAGER, AuditChannel.MCP));
        assertThat(request.alreadyRequested()).isFalse();
        assertThat(cancellations.request(orderNo, "Tekrar", MANAGER, DISPATCHER).alreadyRequested()).isTrue();
        long openTasks = count("""
                select count(*) from pick_task t join order_line ol on ol.id = t.order_line_id
                join customer_order o on o.id = ol.order_id where o.order_no = ? and t.status = 'TODO'
                """, orderNo);

        assertThat(mvc.post().uri("/api/approvals/{id}/approve", request.action().getId())).hasStatusOk()
                .bodyJson().extractingPath("$.decisionNote").isEqualTo(("%s iptal edildi (önceki durum: Toplanıyor). "
                        + "%d bekleyen toplama görevi iptal edildi. Toplanmış 1 kalem (%d adet) rafa iade edildi.")
                        .formatted(orderNo, openTasks, (Integer) task.get("quantity")));
        assertThat(orderStatus(orderNo)).isEqualTo("CANCELLED");
        assertThat(shelf(task)).isEqualTo(onShelf);
        assertThat(jdbc.queryForList("""
                select t.status from pick_task t join order_line ol on ol.id = t.order_line_id
                join customer_order o on o.id = ol.order_id where o.order_no = ? order by t.id
                """, String.class, orderNo)).first().isEqualTo("DONE");
        assertThat(count("""
                select count(*) from pick_task t join order_line ol on ol.id = t.order_line_id
                join customer_order o on o.id = ol.order_id where o.order_no = ? and t.status = 'TODO'
                """, orderNo)).isZero();
        assertThat(count("select count(*) from stock_movement where reason = 'RETURN' and reference_id = ?",
                orderNo)).isEqualTo(1);

        // Teslim edilmiş sipariş iptal edilemez; müşteri başkasının siparişi için talep açamaz.
        String delivered = jdbc.queryForObject(
                "select order_no from customer_order where status = 'DELIVERED' order by id limit 1", String.class);
        assertThatThrownBy(() -> cancellations.request(delivered, "x", MANAGER, DISPATCHER))
                .isInstanceOf(InvalidInputException.class).hasMessageContaining("yalnızca yüklenmeden önce");
        String others = jdbc.queryForObject("select order_no from customer_order where customer_id <> ? "
                + "and status = 'NEW' order by id limit 1", String.class, SeedGenerator.DEMO_CUSTOMER_ID);
        CurrentUser customer = CurrentUser.customer("musteri1", SeedGenerator.DEMO_CUSTOMER_ID);
        assertThatThrownBy(() -> cancellations.request(others, "x", customer,
                new Requester("musteri1", Role.CUSTOMER, AuditChannel.MCP)))
                .isInstanceOf(NotFoundException.class).hasMessage("Sipariş bulunamadı: " + others);
    }

    private PlanDetail proposeAydin() {
        return planning.propose(new ProposePlanCommand(List.of("Aydın"), clock.today().plusDays(1), null),
                DISPATCHER).plan();
    }

    private List<String> orderStatuses(long planId) {
        return jdbc.queryForList("""
                select distinct o.status from customer_order o
                join shipment_stop_order sso on sso.order_id = o.id
                join shipment_stop st on st.id = sso.shipment_stop_id join shipment s on s.id = st.shipment_id
                where s.plan_id = ?
                """, String.class, planId);
    }

    private String planStatus(long planId) {
        return jdbc.queryForObject("select status from shipment_plan where id = ?", String.class, planId);
    }

    private String actionStatus(long actionId) {
        return jdbc.queryForObject("select status from pending_action where id = ?", String.class, actionId);
    }

    private String orderStatus(String orderNo) {
        return jdbc.queryForObject("select status from customer_order where order_no = ?", String.class, orderNo);
    }

    private int quantity(String sku) {
        return jdbc.queryForObject("""
                select s.quantity from stock s join product p on p.id = s.product_id
                join location l on l.id = s.location_id where p.sku = ? and l.code = ?
                """, Integer.class, sku, SeedGenerator.DEMO_LOCATION_CODE);
    }

    private String productName(String sku) {
        return jdbc.queryForObject("select name from product where sku = ?", String.class, sku);
    }

    private int shelf(Map<String, Object> task) {
        return jdbc.queryForObject("select quantity from stock where product_id = ? and location_id = ?",
                Integer.class, task.get("product_id"), task.get("location_id"));
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
}
