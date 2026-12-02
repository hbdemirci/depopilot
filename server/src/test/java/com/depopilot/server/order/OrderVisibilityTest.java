package com.depopilot.server.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.customer.Customer;
import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.Role;
import com.depopilot.server.support.IntegrationTest;
import com.depopilot.server.support.TestData;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/** CUSTOMER yalnızca kendi siparişini görür; başkasının siparişinin varlığı da sızdırılmaz. */
@Transactional
class OrderVisibilityTest extends IntegrationTest {

    @Autowired
    private OrderService orders;

    @Autowired
    private TestData data;

    private Customer owner;
    private Customer other;

    @BeforeEach
    void setUp() {
        Product product = data.product("OVT-0001", "Masa Lambası", 1.2, 0.01);
        owner = data.customer("OVT Sahip", "İzmir", "Bornova");
        other = data.customer("OVT Diğer", "Manisa", "Turgutlu");
        data.order("SP-91001", owner, OrderPriority.NORMAL, LocalDate.of(2031, 5, 2), OrderStatus.NEW, product, 1);
    }

    @Test
    void customerSeesOwnOrder() {
        var order = orders.getVisibleOrder("SP-91001", CurrentUser.customer("sahip", owner.getId()));
        assertThat(order.customer().name()).isEqualTo("OVT Sahip");
    }

    @Test
    void customerCannotSeeOthersOrderAndGetsSameMessageAsMissingOrder() {
        assertThatThrownBy(() -> orders.getVisibleOrder("SP-91001", CurrentUser.customer("diger", other.getId())))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Sipariş bulunamadı: SP-91001");
        assertThatThrownBy(() -> orders.getVisibleOrder("SP-91999", CurrentUser.customer("diger", other.getId())))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Sipariş bulunamadı: SP-91999");
    }

    @Test
    void staffSeesAnyOrder() {
        assertThat(orders.getVisibleOrder("91001", new CurrentUser("mudur", Role.MANAGER, null)).orderNo()).isEqualTo("SP-91001");
    }
}
