package com.depopilot.server.picking;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.approval.ApprovalService;
import com.depopilot.server.approval.Requester;
import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.planning.PlanningService;
import com.depopilot.server.planning.ProposePlanCommand;
import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.JwtTokenService;
import com.depopilot.server.security.Role;
import com.depopilot.server.simulator.DemoDataService;
import com.depopilot.server.simulator.SimulationClock;
import com.depopilot.server.support.SeededIntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Toplayıcı ekranının REST uçları ({@code /api/picking}), gerçek imzalı toplayıcı token'larıyla: görev listesi,
 * "Toplandı", başkasının görevi, tekrar tamamlama ve audit kaydı.
 */
class PickingApiTest extends SeededIntegrationTest {

    @Autowired
    private DemoDataService demoData;

    @Autowired
    private SimulationClock clock;

    @Autowired
    private PlanningService planning;

    @Autowired
    private ApprovalService approvals;

    @Autowired
    private JwtTokenService tokens;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockMvcTester mvc;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Test
    void pickerSeesOwnTasksAndCompletesThemInOrder() {
        PlanDetail plan = planning.propose(new ProposePlanCommand(List.of("Aydın"), clock.today().plusDays(1), null),
                new Requester("sevkiyat", Role.DISPATCHER, AuditChannel.MCP)).plan();
        approvals.approve(plan.actionId(), new CurrentUser("test-mudur", Role.MANAGER, null));
        Map<String, Object> first = jdbc.queryForMap("""
                select u.username, t.id as task_id, t.quantity, t.location_id, ol.product_id from pick_task t
                join pick_list l on l.id = t.pick_list_id join app_user u on u.id = l.picker_id
                join order_line ol on ol.id = t.order_line_id join shipment s on s.id = l.shipment_id
                where s.plan_id = ? order by l.id, t.sequence limit 1
                """, plan.id());
        String picker = (String) first.get("username");
        String other = "toplayici1".equals(picker) ? "toplayici2" : "toplayici1";
        long taskId = ((Number) first.get("task_id")).longValue();
        int onShelf = shelf(first);

        var mine = assertThat(get("/api/picking/my-tasks", picker)).hasStatusOk().bodyJson();
        mine.extractingPath("$.tasks[0].taskId").isEqualTo((int) taskId);
        mine.extractingPath("$.tasks[0].sequence").isEqualTo(1);
        mine.extractingPath("$.lists[0].planId").isEqualTo(plan.id().intValue());

        // Başkasının görevi görünmez ve tamamlanamaz.
        assertThat(post("/api/picking/tasks/" + taskId + "/complete", other)).hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.detail").isEqualTo("Toplama görevi bulunamadı: " + taskId);

        var done = assertThat(post("/api/picking/tasks/" + taskId + "/complete", picker)).hasStatusOk().bodyJson();
        done.extractingPath("$.task.status").isEqualTo("DONE");
        // Siparişin başka bekleyen görevi varsa PICKING, yoksa PICKED.
        done.extractingPath("$.orderStatus").isEqualTo(jdbc.queryForObject("""
                select case when exists (select 1 from pick_task t2 join order_line ol2 on ol2.id = t2.order_line_id
                                         where ol2.order_id = ol.order_id and t2.status = 'TODO')
                            then 'PICKING' else 'PICKED' end
                from pick_task t join order_line ol on ol.id = t.order_line_id where t.id = ?
                """, String.class, taskId));
        assertThat(shelf(first)).isEqualTo(onShelf - (Integer) first.get("quantity"));
        assertThat(jdbc.queryForMap("""
                select channel, success, arguments::text as arguments from audit_log
                where username = ? and action = 'POST /api/picking/tasks/{id}/complete' order by id desc limit 1
                """, picker)).containsEntry("channel", "REST").containsEntry("success", true)
                .containsEntry("arguments", "{\"taskId\": " + taskId + "}");

        assertThat(post("/api/picking/tasks/" + taskId + "/complete", picker)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.detail").isEqualTo("Görev #" + taskId + " zaten tamamlanmış.");
        assertThat(get("/api/picking/my-tasks?limit=0", picker)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private MvcTestResult get(String uri, String picker) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(picker)).exchange();
    }

    private MvcTestResult post(String uri, String picker) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(picker)).exchange();
    }

    private String bearer(String picker) {
        return "Bearer " + tokens.issue(new CurrentUser(picker, Role.PICKER, null)).value();
    }

    private int shelf(Map<String, Object> task) {
        return jdbc.queryForObject("select quantity from stock where product_id = ? and location_id = ?",
                Integer.class, task.get("product_id"), task.get("location_id"));
    }
}
