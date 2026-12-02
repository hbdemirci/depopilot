package com.depopilot.server.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.order.OrderService;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.order.OrderViews.OrderDetail;
import com.depopilot.server.support.SeededIntegrationTest;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OrderGeneratorTest extends SeededIntegrationTest {

    @Autowired
    private OrderGenerator generator;

    @Autowired
    private DemoDataService demoData;

    @Autowired
    private OrderService orders;

    @Autowired
    private SimulationClock clock;

    @BeforeEach
    void reset() {
        demoData.reset();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void generatedOrdersContinueNumberingAndAreValid() {
        List<String> created = generator.generate(5);

        assertThat(created).containsExactly("SP-10567", "SP-10568", "SP-10569", "SP-10570", "SP-10571");
        for (String orderNo : created) {
            OrderDetail order = orders.getByOrderNo(orderNo);
            assertThat(order.status()).isEqualTo(OrderStatus.NEW);
            assertThat(order.lines()).isNotEmpty();
            assertThat(order.dueDate()).isBetween(clock.today(), clock.today().plusDays(1));
            assertThat(order.createdAt()).isBeforeOrEqualTo(clock.now());
        }
    }

    @Test
    void sameSeedAfterResetProducesSameOrders() {
        List<String> first = describe(generator.generate(3));
        demoData.reset();
        List<String> second = describe(generator.generate(3));
        assertThat(second).isEqualTo(first);
    }

    @Test
    void ordersCreatedAfterCutoffAreDueTomorrow() {
        // Bugünün 15:00'ine (cutoff sonrası) sar
        long minutesUntil15 = Duration.between(clock.now(), clock.today().atTime(15, 0)).toMinutes();
        if (minutesUntil15 > 0) {
            clock.advance(Duration.ofMinutes(minutesUntil15));
        }
        for (String orderNo : generator.generate(4)) {
            assertThat(orders.getByOrderNo(orderNo).dueDate()).isEqualTo(clock.today().plusDays(1));
        }
    }

    /** Zaman ve numaradan bağımsız sipariş içeriği. */
    private List<String> describe(List<String> orderNos) {
        return orderNos.stream().map(orders::getByOrderNo)
                .map(o -> o.orderNo() + "|" + o.customer().id() + "|" + o.priority() + "|" + o.lines().stream()
                        .map(l -> l.sku() + "x" + l.quantity()).toList())
                .toList();
    }
}
