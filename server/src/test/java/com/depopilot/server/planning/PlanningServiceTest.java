package com.depopilot.server.planning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depopilot.server.approval.ApprovalService;
import com.depopilot.server.approval.Requester;
import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.planning.PlanViews.DroppedOrderView;
import com.depopilot.server.planning.PlanViews.OrderRef;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.planning.PlanViews.ShipmentView;
import com.depopilot.server.planning.PlanViews.StopView;
import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.Role;
import com.depopilot.server.simulator.DemoDataService;
import com.depopilot.server.simulator.SimulationClock;
import com.depopilot.server.simulator.seed.SeedGenerator;
import com.depopilot.server.support.SeededIntegrationTest;
import com.depopilot.server.support.WithJwtUser;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** Plan önerisi demo verisi üzerinde: aday seçimi, kısıtlar, stok, araç rezervasyonu ve kalıcılık. */
@WithJwtUser
class PlanningServiceTest extends SeededIntegrationTest {

    private static final String USER = "test-dispatcher";
    private static final Requester REQUESTER = new Requester(USER, Role.DISPATCHER, AuditChannel.MCP);
    private static final CurrentUser MANAGER = new CurrentUser("mudur", Role.MANAGER, null);

    @Autowired
    private PlanningService planning;

    @Autowired
    private DemoDataService demoData;

    @Autowired
    private ApprovalService approvals;

    @Autowired
    private SimulationClock clock;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockMvcTester mvc;

    private LocalDate tomorrow;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
        tomorrow = clock.today().plusDays(1);
    }

    @Test
    void proposalCoversEveryCandidateOrderWithinVehicleLimits() {
        long newOrdersBefore = countNewOrders();

        PlanProposal proposal = propose(List.of("izmir", "MANİSA"), tomorrow);

        assertThat(proposal.created()).isTrue();
        PlanDetail plan = proposal.plan();
        assertThat(plan.status()).isEqualTo(PlanStatus.PROPOSED);
        assertThat(plan.statusLabel()).isEqualTo("Önerildi");
        assertThat(plan.cities()).containsExactly("İzmir", "Manisa");
        assertThat(plan.deliveryDate()).isEqualTo(tomorrow);
        assertThat(plan.createdBy()).isEqualTo(USER);

        // Teslim tarihi yarın veya öncesi olan (gecikenler dahil) tüm yeni siparişler ya planda ya da düşülmüş.
        List<String> candidates = jdbc.queryForList("""
                select o.order_no from customer_order o join customer c on c.id = o.customer_id
                where o.status = 'NEW' and o.due_date <= ? and c.city in ('İzmir', 'Manisa')
                """, String.class, tomorrow);
        assertThat(candidates).isNotEmpty();
        assertThat(proposal.candidateOrders()).isEqualTo(candidates.size());
        List<String> planned = plannedOrderNos(plan);
        List<String> dropped = plan.droppedOrders().stream().map(DroppedOrderView::orderNo).toList();
        assertThat(planned).doesNotHaveDuplicates().doesNotContainAnyElementsOf(dropped);
        List<String> all = new ArrayList<>(planned);
        all.addAll(dropped);
        assertThat(all).containsExactlyInAnyOrderElementsOf(candidates);
        assertThat(plan.orderCount()).isEqualTo(planned.size());
        assertThat(plan.metrics().droppedOrderCount())
                .isEqualTo(plan.droppedOrders().stream().filter(d -> d.reason() == DropReason.CAPACITY).count());

        // Yalnızca müsait araçlar, her biri bir kez; kapasite ve durak sınırı aşılmaz.
        List<String> available = jdbc.queryForList("select plate from vehicle where status = 'AVAILABLE'",
                String.class);
        assertThat(plan.shipments()).isNotEmpty();
        assertThat(plan.shipments()).extracting(s -> s.vehicle().plate()).doesNotHaveDuplicates()
                .isSubsetOf(available);
        assertThat(plan.metrics().vehicleCount()).isEqualTo(plan.shipments().size());
        for (ShipmentView s : plan.shipments()) {
            assertThat(s.status()).isEqualTo(ShipmentStatus.PLANNED);
            assertThat(s.totalWeightKg()).isLessThanOrEqualTo(s.vehicle().maxWeightKg());
            assertThat(s.totalVolumeM3()).isLessThanOrEqualTo(s.vehicle().maxVolumeM3());
            assertThat(s.stopCount()).isBetween(1, 30);
            assertThat(s.stops()).extracting(StopView::sequence)
                    .containsExactlyElementsOf(IntStream.rangeClosed(1, s.stopCount()).boxed().toList());
            assertThat(s.stops()).extracting(StopView::city).isSubsetOf("İzmir", "Manisa");
            assertThat(s.distanceKm()).isPositive();
        }
        // Aynı müşterinin siparişleri tek durakta.
        assertThat(plan.shipments().stream().flatMap(s -> s.stops().stream()).map(StopView::customerId))
                .doesNotHaveDuplicates();

        assertThat(plan.comparison().summary()).startsWith("Basit plana göre");
        assertThat(plan.comparison().baselineVehicleCount()).isEqualTo(plan.baselineMetrics().vehicleCount());
        assertThat(plan.comparison().vehicleCountDiff())
                .isEqualTo(plan.metrics().vehicleCount() - plan.baselineMetrics().vehicleCount());

        // Öneri hiçbir siparişin durumunu değiştirmez.
        assertThat(countNewOrders()).isEqualTo(newOrdersBefore);

        // Kayıtlı plan aynen geri okunur (JSON sütunları dahil).
        assertThat(planning.get(plan.id())).usingRecursiveComparison().ignoringFields("createdAt").isEqualTo(plan);
    }

    @Test
    void ordersWithoutEnoughStockAreDroppedWithReason() {
        LocalDate due = jdbc.queryForObject("select due_date from customer_order where order_no = ?",
                LocalDate.class, SeedGenerator.DEMO_ORDER_NO);
        jdbc.update("""
                update stock set quantity = 0 where product_id in (
                    select l.product_id from order_line l join customer_order o on o.id = l.order_id
                    where o.order_no = ?)
                """, SeedGenerator.DEMO_ORDER_NO);

        PlanProposal proposal = propose(List.of("İzmir"), due.isBefore(clock.today()) ? clock.today() : due);

        PlanDetail plan = proposal.plan();
        assertThat(plan.droppedOrders()).filteredOn(d -> d.orderNo().equals(SeedGenerator.DEMO_ORDER_NO))
                .singleElement()
                .satisfies(d -> {
                    assertThat(d.reason()).isEqualTo(DropReason.INSUFFICIENT_STOCK);
                    assertThat(d.reasonLabel()).isEqualTo("Yetersiz stok");
                });
        assertThat(plannedOrderNos(plan)).doesNotContain(SeedGenerator.DEMO_ORDER_NO);
        assertThat(proposal.insufficientStockOrders()).isEqualTo(
                (int) plan.droppedOrders().stream().filter(d -> d.reason() == DropReason.INSUFFICIENT_STOCK).count());
    }

    @Test
    void sameInputGivesSamePlan() {
        PlanDetail first = propose(List.of("Manisa"), tomorrow).plan();
        PlanDetail second = propose(List.of("Manisa"), tomorrow).plan();

        assertThat(second.id()).isNotEqualTo(first.id());
        assertThat(routes(second)).isEqualTo(routes(first));
        assertThat(second.metrics().totalKm()).isEqualTo(first.metrics().totalKm());
        assertThat(second.baselineMetrics().totalKm()).isEqualTo(first.baselineMetrics().totalKm());
    }

    @Test
    void explicitVehiclesAreMatchedByPlateOrIdAndReservedVehiclesAreRejected() {
        long vanId = jdbc.queryForObject("select id from vehicle where plate = '35 DP 102'", Long.class);
        PlanDetail plan = propose(List.of("Manisa"), tomorrow, List.of("35dp101", String.valueOf(vanId))).plan();
        assertThat(plan.shipments()).extracting(s -> s.vehicle().plate()).isSubsetOf("35 DP 101", "35 DP 102");

        // Onaylanmış bir plandaki araç aynı gün için başka plana alınamaz.
        approvals.approve(plan.actionId(), MANAGER);
        String reserved = plan.shipments().getFirst().vehicle().plate();
        assertThatThrownBy(() -> propose(List.of("İzmir"), tomorrow, List.of(reserved)))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage(reserved + " plakalı araç " + tomorrow + " için onaylanmış başka bir planda.");
        PlanDetail withoutReserved = propose(List.of("İzmir"), tomorrow).plan();
        assertThat(withoutReserved.shipments()).extracting(s -> s.vehicle().plate()).doesNotContain(reserved);
        // Başka bir gün için araç serbesttir.
        assertThat(propose(List.of("İzmir"), tomorrow.plusDays(1), List.of(reserved)).created()).isTrue();
    }

    @Test
    void invalidInputIsRejectedWithTurkishMessages() {
        assertThatThrownBy(() -> propose(List.of("Ankara"), tomorrow))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage("Bilinmeyen şehir: 'Ankara'. Geçerli şehirler: Aydın, İzmir, Manisa.");
        assertThatThrownBy(() -> propose(List.of(" "), tomorrow))
                .isInstanceOf(InvalidInputException.class).hasMessageStartingWith("En az bir şehir");
        assertThatThrownBy(() -> propose(List.of("İzmir"), clock.today().minusDays(1)))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage("Teslim tarihi geçmişte olamaz: " + clock.today().minusDays(1) + ". Bugün "
                        + clock.today() + ".");
        assertThatThrownBy(() -> propose(List.of("İzmir"), tomorrow, List.of("35 DP 302")))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage("35 DP 302 plakalı araç planlamaya alınamaz: Bakımda.");
        assertThatThrownBy(() -> propose(List.of("İzmir"), tomorrow, List.of("06 ABC 1")))
                .isInstanceOf(InvalidInputException.class).hasMessageStartingWith("Araç bulunamadı: '06 ABC 1'");
        assertThatThrownBy(() -> planning.get(999_999))
                .isInstanceOf(NotFoundException.class).hasMessage("Plan bulunamadı: 999999");
    }

    @Test
    void commaSeparatedCitiesAreSplit() {
        assertThat(propose(List.of("aydın, Manisa"), tomorrow).cities()).containsExactly("Aydın", "Manisa");
    }

    @Test
    void plansAreAvailableOverRest() {
        PlanDetail plan = propose(List.of("Manisa"), tomorrow).plan();
        ShipmentView first = plan.shipments().getFirst();

        var detail = assertThat(mvc.get().uri("/api/plans/{id}", plan.id())).hasStatusOk().bodyJson();
        detail.extractingPath("$.status").isEqualTo("PROPOSED");
        detail.extractingPath("$.cities[0]").isEqualTo("Manisa");
        detail.extractingPath("$.metrics.vehicleCount").isEqualTo(plan.metrics().vehicleCount());
        detail.extractingPath("$.comparison.summary").isEqualTo(plan.comparison().summary());
        detail.extractingPath("$.shipments[0].vehicle.plate").isEqualTo(first.vehicle().plate());
        detail.extractingPath("$.shipments[0].stops[0].lat").isEqualTo(first.stops().getFirst().lat());
        detail.extractingPath("$.shipments[0].stops[0].orders[0].orderNo")
                .isEqualTo(first.stops().getFirst().orders().getFirst().orderNo());

        PlanDetail newer = propose(List.of("İzmir"), tomorrow).plan();
        var list = assertThat(mvc.get().uri("/api/plans").param("size", "1")).hasStatusOk().bodyJson();
        list.extractingPath("$.items[0].id").isEqualTo(newer.id().intValue());
        list.extractingPath("$.items[0].statusLabel").isEqualTo("Önerildi");
        list.extractingPath("$.totalItems").isEqualTo(2);
        list.extractingPath("$.hasMore").isEqualTo(true);

        assertThat(mvc.get().uri("/api/plans/{id}", 999_999))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.detail").isEqualTo("Plan bulunamadı: 999999");
    }

    private PlanProposal propose(List<String> cities, LocalDate date) {
        return propose(cities, date, null);
    }

    private PlanProposal propose(List<String> cities, LocalDate date, List<String> vehicles) {
        return planning.propose(new ProposePlanCommand(cities, date, vehicles), REQUESTER);
    }

    private long countNewOrders() {
        return jdbc.queryForObject("select count(*) from customer_order where status = 'NEW'", Long.class);
    }

    private static List<String> plannedOrderNos(PlanDetail plan) {
        return plan.shipments().stream()
                .flatMap(s -> s.stops().stream())
                .flatMap(st -> st.orders().stream())
                .map(OrderRef::orderNo)
                .toList();
    }

    /** Araç plakası + müşteri sırası; kimliklerden ve sürelerden bağımsız rota imzası. */
    private static List<String> routes(PlanDetail plan) {
        return plan.shipments().stream()
                .map(s -> s.vehicle().plate() + ":" + s.stops().stream().map(st -> st.customerId().toString())
                        .toList())
                .toList();
    }
}
