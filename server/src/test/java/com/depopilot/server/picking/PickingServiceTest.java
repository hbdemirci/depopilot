package com.depopilot.server.picking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import com.depopilot.server.approval.ApprovalService;
import com.depopilot.server.approval.Requester;
import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.catalog.Product;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.customer.Customer;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.fleet.VehicleType;
import com.depopilot.server.optimization.picking.PickPoint;
import com.depopilot.server.optimization.picking.PickRoute;
import com.depopilot.server.optimization.picking.PickRouteMethod;
import com.depopilot.server.optimization.picking.PickRouter;
import com.depopilot.server.order.CustomerOrder;
import com.depopilot.server.order.OrderPriority;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.picking.PickingViews.CompletedTask;
import com.depopilot.server.picking.PickingViews.MyPickTasks;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.planning.PlanningService;
import com.depopilot.server.planning.ProposePlanCommand;
import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.Role;
import com.depopilot.server.support.IntegrationTest;
import com.depopilot.server.support.TestData;
import com.depopilot.server.warehouse.Location;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Toplama listesi üretimi (raf ayırma, rota sırası, toplayıcı ataması) ve görev tamamlama; küçük, elle kurulmuş
 * veriyle. Hata ve geri alma senaryoları seed'li {@code ApprovalFlowTest}'te.
 */
@Transactional
class PickingServiceTest extends IntegrationTest {

    private static final String VAN = "16 PCK 01";
    private static final Requester REQUESTER = new Requester("test-sevkiyat", Role.DISPATCHER, AuditChannel.REST);
    private static final CurrentUser MANAGER = new CurrentUser("test-mudur", Role.MANAGER, null);
    private static final CurrentUser PICKER_A = new CurrentUser("pck-a", Role.PICKER, null);
    private static final CurrentUser PICKER_B = new CurrentUser("pck-b", Role.PICKER, null);

    @Autowired
    private PlanningService planning;

    @Autowired
    private ApprovalService approvals;

    @Autowired
    private PickingService picking;

    @Autowired
    private PickListRepository lists;

    @Autowired
    private TestData data;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Clock clock;

    private LocalDate today;
    private Customer customer;

    @BeforeEach
    void setUp() {
        today = LocalDate.now(clock);
        customer = data.customer("PCK Müşterisi", "Bursa", "Nilüfer");
        data.vehicle(VAN, VehicleType.PANELVAN, VehicleStatus.AVAILABLE);
        data.user(PICKER_A.username(), Role.PICKER);
        data.user(PICKER_B.username(), Role.PICKER);
    }

    @Test
    void linesAreAllocatedToShelvesAndSequencedByTheRouter() {
        Product speaker = data.product("PCK-0001", "Hoparlör", 1.0, 0.01);
        data.stock(speaker, data.location("A", 1, 1), 2); // tek başına yetmez
        Location near = data.location("E", 10, 1);
        data.stock(speaker, near, 10);
        data.stock(speaker, data.location("J", 18, 1), 10); // yeter ama istasyona daha uzak
        Product cable = data.product("PCK-0002", "Kablo", 0.2, 0.001);
        Location small = data.location("B", 2, 1);
        data.stock(cable, small, 3);
        Location large = data.location("H", 15, 1);
        data.stock(cable, large, 4); // hiçbir raf tek başına yetmez: en çok stoğu olandan başlanır

        CustomerOrder order = data.order("SP-81001", customer, OrderPriority.NORMAL, today, OrderStatus.NEW,
                speaker, 4);
        order.addLine(cable, 6);
        data.save(order);

        PlanDetail plan = approvePlan();

        PickList list = lists.findByPlanId(plan.id()).getFirst();
        assertThat(list.getPicker().getUsername()).isEqualTo(PICKER_A.username());
        assertThat(list.getStatus()).isEqualTo(PickListStatus.OPEN);
        assertThat(list.getTasks()).extracting(t -> t.getLocation().getCode(), PickTask::getQuantity)
                .containsExactlyInAnyOrder(tuple("E-10-1", 4), tuple("H-15-1", 4), tuple("B-02-1", 2));
        assertThat(list.getTasks()).extracting(PickTask::getSequence).containsExactly(1, 2, 3);

        // Sıra, ayırma sırasındaki noktalar (kalem sırası, kalem içinde büyükten küçüğe) için yönlendiricinin sırasıdır.
        List<Location> allocated = List.of(near, large, small);
        PickRoute expected = new PickRouter(PickingService.LAYOUT).route(IntStream.range(0, allocated.size())
                .mapToObj(i -> new PickPoint(i, allocated.get(i).getAisle().charAt(0) - 'A', allocated.get(i).getX(),
                        allocated.get(i).getY()))
                .toList(), PickRouteMethod.NEAREST_NEIGHBOR_2OPT);
        assertThat(list.getWalkingDistanceM()).isCloseTo(expected.distanceM(), within(1e-9));
        assertThat(list.getTasks()).extracting(t -> t.getLocation().getCode()).containsExactlyElementsOf(
                expected.sequence().stream().map(i -> allocated.get(i.intValue()).getCode()).toList());

        // Bekleyen görevler stoğu ayırır: planlama serbest stoğu eldeki − bekleyen olarak görür.
        assertThat(picking.reservedByProduct(List.of(speaker.getId(), cable.getId())))
                .containsEntry(speaker.getId(), 4L).containsEntry(cable.getId(), 6L);
        assertThat(status("SP-81001")).isEqualTo("PLANNED");
    }

    @Test
    void completingTasksMovesStockAndAdvancesTheOrder() {
        Product speaker = data.product("PCK-0003", "Hoparlör", 1.0, 0.01);
        data.stock(speaker, data.location("C", 5, 1), 5);
        Product cable = data.product("PCK-0004", "Kablo", 0.2, 0.001);
        data.stock(cable, data.location("D", 6, 2), 5);
        CustomerOrder order = data.order("SP-81002", customer, OrderPriority.NORMAL, today, OrderStatus.NEW,
                speaker, 2);
        order.addLine(cable, 3);
        data.save(order);
        approvePlan();

        MyPickTasks mine = picking.myTasks(PICKER_A, 20);
        assertThat(mine.totalTodo()).isEqualTo(2);
        assertThat(mine.lists()).singleElement().satisfies(l -> {
            assertThat(l.vehiclePlate()).isEqualTo(VAN);
            assertThat(l.remainingCount()).isEqualTo(2);
        });
        assertThat(picking.myTasks(PICKER_B, 20).totalTodo()).isZero();

        CompletedTask first = picking.complete(mine.tasks().get(0).taskId(), PICKER_A);
        assertThat(first.orderStatus()).isEqualTo(OrderStatus.PICKING);
        assertThat(first.list().status()).isEqualTo(PickListStatus.IN_PROGRESS);
        assertThat(first.next().taskId()).isEqualTo(mine.tasks().get(1).taskId());
        assertThat(first.remainingTodo()).isEqualTo(1);

        CompletedTask last = picking.complete(mine.tasks().get(1).taskId(), PICKER_A);
        assertThat(last.orderStatus()).isEqualTo(OrderStatus.PICKED);
        assertThat(last.list().status()).isEqualTo(PickListStatus.DONE);
        assertThat(last.next()).isNull();
        assertThat(status("SP-81002")).isEqualTo("PICKED");

        assertThat(jdbc.queryForList("""
                select p.sku || ' ' || m.delta || ' ' || m.reference_id || ' ' || m.created_by
                from stock_movement m join product p on p.id = m.product_id
                where m.reason = 'PICK' and m.reference_id = 'SP-81002' order by p.sku
                """, String.class)).containsExactly("PCK-0003 -2 SP-81002 pck-a", "PCK-0004 -3 SP-81002 pck-a");
        assertThat(jdbc.queryForObject("select quantity from stock where product_id = ?", Integer.class,
                speaker.getId())).isEqualTo(3);
        assertThat(picking.reservedByProduct(List.of(speaker.getId()))).isEmpty();

        // Başkasının görevi "bulunamadı"; tamamlanmış görev tekrar tamamlanamaz.
        long taskId = mine.tasks().get(0).taskId();
        assertThatThrownBy(() -> picking.complete(taskId, PICKER_B))
                .isInstanceOf(NotFoundException.class).hasMessage("Toplama görevi bulunamadı: " + taskId);
        assertThatThrownBy(() -> picking.complete(taskId, PICKER_A))
                .isInstanceOf(InvalidInputException.class).hasMessage("Görev #" + taskId + " zaten tamamlanmış.");
    }

    @Test
    void listsAreSpreadOverPickersByOpenLoad() {
        data.vehicle("16 PCK 02", VehicleType.PANELVAN, VehicleStatus.AVAILABLE);
        // İki ayrı sefer çıksın diye iki müşterinin 700 kg'lık siparişleri tek araca (1200 kg) sığmaz.
        Product crate = data.product("PCK-0006", "Ağır Kasa", 700, 1.0);
        data.stock(crate, data.location("G", 4, 1), 5);
        Customer other = data.customer("PCK Diğer", "Bursa", "Osmangazi");
        data.order("SP-81003", customer, OrderPriority.NORMAL, today, OrderStatus.NEW, crate, 1);
        data.order("SP-81004", other, OrderPriority.NORMAL, today, OrderStatus.NEW, crate, 1);

        PlanDetail plan = planning.propose(new ProposePlanCommand(List.of("Bursa"), today, null), REQUESTER).plan();
        assertThat(plan.shipments()).hasSize(2);
        approvals.approve(plan.actionId(), MANAGER);

        assertThat(lists.findByPlanId(plan.id())).extracting(l -> l.getPicker().getUsername())
                .containsExactly(PICKER_A.username(), PICKER_B.username());
    }

    private PlanDetail approvePlan() {
        PlanDetail plan = planning.propose(new ProposePlanCommand(List.of("Bursa"), today, List.of(VAN)), REQUESTER)
                .plan();
        approvals.approve(plan.actionId(), MANAGER);
        return plan;
    }

    private String status(String orderNo) {
        return jdbc.queryForObject("select status from customer_order where order_no = ?", String.class, orderNo);
    }
}
