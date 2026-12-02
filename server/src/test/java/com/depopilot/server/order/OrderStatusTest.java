package com.depopilot.server.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depopilot.server.customer.Customer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class OrderStatusTest {

    @Test
    void happyPathTransitionsAreAllowed() {
        assertThat(OrderStatus.NEW.canTransitionTo(OrderStatus.PLANNED)).isTrue();
        assertThat(OrderStatus.PLANNED.canTransitionTo(OrderStatus.PICKING)).isTrue();
        assertThat(OrderStatus.PICKING.canTransitionTo(OrderStatus.PICKED)).isTrue();
        assertThat(OrderStatus.PICKED.canTransitionTo(OrderStatus.LOADED)).isTrue();
        assertThat(OrderStatus.LOADED.canTransitionTo(OrderStatus.IN_TRANSIT)).isTrue();
        assertThat(OrderStatus.IN_TRANSIT.canTransitionTo(OrderStatus.DELIVERED)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"NEW", "PLANNED", "PICKING", "PICKED"})
    void ordersCanBeCancelledBeforeLoading(OrderStatus status) {
        assertThat(status.isCancellable()).isTrue();
        assertThat(status.canTransitionTo(OrderStatus.CANCELLED)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"LOADED", "IN_TRANSIT", "DELIVERED", "CANCELLED"})
    void ordersCannotBeCancelledAfterLoading(OrderStatus status) {
        assertThat(status.isCancellable()).isFalse();
        assertThat(status.canTransitionTo(OrderStatus.CANCELLED)).isFalse();
    }

    @Test
    void invalidTransitionIsRejectedWithTurkishMessage() {
        var order = new CustomerOrder("SP-1", new Customer("A", "B", "İzmir", "Konak", 38.4, 27.1),
                OrderPriority.NORMAL, LocalDate.of(2031, 1, 1), null, LocalDateTime.of(2031, 1, 1, 9, 0));
        assertThatThrownBy(() -> order.transitionTo(OrderStatus.DELIVERED))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Sipariş Yeni durumundan Teslim edildi durumuna geçemez: SP-1");
    }
}
