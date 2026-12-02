package com.depopilot.server.planning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.customer.Customer;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.fleet.VehicleType;
import com.depopilot.server.order.OrderPriority;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.planning.PlanViews.DroppedOrderView;
import com.depopilot.server.planning.PlanViews.OrderRef;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.support.IntegrationTest;
import com.depopilot.server.support.TestData;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Aday sipariş seçimi ve öncelik sırasıyla stok ayırma; küçük, elle kurulmuş veriyle. */
@Transactional
class PlanningStockAllocationTest extends IntegrationTest {

    private static final String VAN = "16 PST 01";

    @Autowired
    private PlanningService planning;

    @Autowired
    private TestData data;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Clock clock;

    private LocalDate today;
    private Customer nilufer;
    private Customer osmangazi;

    @BeforeEach
    void setUp() {
        today = LocalDate.now(clock);
        nilufer = data.customer("PST Nilüfer Müşterisi", "Bursa", "Nilüfer");
        osmangazi = data.customer("PST Osmangazi Müşterisi", "Bursa", "Osmangazi");
        data.vehicle(VAN, VehicleType.PANELVAN, VehicleStatus.AVAILABLE);
    }

    @Test
    void stockIsAllocatedByPriorityAndPlannedOrdersReserveStock() {
        Product speaker = data.product("PST-0001", "Hoparlör", 1.0, 0.01);
        data.stock(speaker, data.location("A", 1, 1), 5);
        Product cable = data.product("PST-0002", "Kablo", 0.2, 0.001);
        data.stock(cable, data.location("A", 1, 2), 4);

        // Aynı ürün için 5 adet stok: ekspres sipariş önce alır, normal sipariş açıkta kalır.
        order("SP-80001", nilufer, OrderPriority.NORMAL, today, OrderStatus.NEW, speaker, 3);
        order("SP-80002", osmangazi, OrderPriority.EXPRESS, today, OrderStatus.NEW, speaker, 3);
        // Planlanmış (henüz toplanmamış) sipariş 3 kabloyu ayırır; serbest 1 kalır.
        order("SP-80003", nilufer, OrderPriority.NORMAL, today, OrderStatus.PLANNED, cable, 3);
        order("SP-80004", osmangazi, OrderPriority.NORMAL, today.plusDays(1), OrderStatus.NEW, cable, 2);
        order("SP-80005", nilufer, OrderPriority.NORMAL, today.plusDays(1), OrderStatus.NEW, cable, 1);
        // Aday olmayanlar: teslim tarihi sonra, iptal, teslim edilmiş.
        order("SP-80006", nilufer, OrderPriority.EXPRESS, today.plusDays(2), OrderStatus.NEW, cable, 1);
        order("SP-80007", nilufer, OrderPriority.NORMAL, today, OrderStatus.CANCELLED, cable, 1);
        order("SP-80008", osmangazi, OrderPriority.NORMAL, today, OrderStatus.DELIVERED, speaker, 1);

        PlanProposal proposal = planning.propose(
                new ProposePlanCommand(List.of("bursa"), today.plusDays(1), List.of(VAN)), "test");

        assertThat(proposal.candidateOrders()).isEqualTo(4);
        assertThat(proposal.insufficientStockOrders()).isEqualTo(2);
        PlanDetail plan = proposal.plan();
        assertThat(plan.droppedOrders()).extracting(DroppedOrderView::orderNo, DroppedOrderView::reason)
                .containsExactly(
                        tuple("SP-80001", DropReason.INSUFFICIENT_STOCK),
                        tuple("SP-80004", DropReason.INSUFFICIENT_STOCK));
        assertThat(plan.shipments()).singleElement().satisfies(s -> {
            assertThat(s.vehicle().plate()).isEqualTo(VAN);
            assertThat(s.stops()).hasSize(2);
            assertThat(s.stops().stream().flatMap(st -> st.orders().stream()).map(OrderRef::orderNo))
                    .containsExactlyInAnyOrder("SP-80002", "SP-80005");
            assertThat(s.totalWeightKg()).isEqualTo(3.2);
        });
    }

    @Test
    void noPlanIsSavedWhenThereIsNothingToPlan() {
        Product empty = data.product("PST-0003", "Stoksuz Ürün", 1.0, 0.01);
        long plansBefore = countPlans();

        PlanProposal none = planning.propose(new ProposePlanCommand(List.of("Bursa"), today, List.of(VAN)), "test");
        assertThat(none.created()).isFalse();
        assertThat(none.candidateOrders()).isZero();
        assertThat(none.cities()).containsExactly("Bursa");

        order("SP-80010", nilufer, OrderPriority.NORMAL, today, OrderStatus.NEW, empty, 1);
        PlanProposal noStock = planning.propose(new ProposePlanCommand(List.of("Bursa"), today, List.of(VAN)), "test");
        assertThat(noStock.created()).isFalse();
        assertThat(noStock.candidateOrders()).isEqualTo(1);
        assertThat(noStock.insufficientStockOrders()).isEqualTo(1);

        assertThat(countPlans()).isEqualTo(plansBefore);
    }

    private void order(String orderNo, Customer customer, OrderPriority priority, LocalDate due, OrderStatus status,
            Product product, int quantity) {
        data.order(orderNo, customer, priority, due, status, product, quantity);
    }

    private long countPlans() {
        return jdbc.queryForObject("select count(*) from shipment_plan", Long.class);
    }
}
