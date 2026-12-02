package com.depopilot.server.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.customer.Customer;
import com.depopilot.server.support.IntegrationTest;
import com.depopilot.server.support.TestData;
import com.depopilot.server.support.WithJwtUser;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@WithJwtUser
class OrderApiTest extends IntegrationTest {

    private static final LocalDate TOMORROW = LocalDate.of(2031, 5, 2);
    private static final LocalDate TODAY = LocalDate.of(2031, 5, 1);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestData data;

    @BeforeEach
    void setUp() {
        Product tv = data.product("OAT-0001", "Televizyon", 12.5, 0.15);
        Product cable = data.product("OAT-0002", "HDMI Kablo", 0.2, 0.001);
        Customer izmir = data.customer("OAT İzmir Müşterisi", "İzmir", "Konak");
        Customer manisa = data.customer("OAT Manisa Müşterisi", "Manisa", "Akhisar");

        data.order("SP-90001", izmir, OrderPriority.NORMAL, TOMORROW, OrderStatus.NEW, tv, 2);
        data.order("SP-90002", izmir, OrderPriority.EXPRESS, TOMORROW, OrderStatus.NEW, cable, 1);
        data.order("SP-90003", manisa, OrderPriority.NORMAL, TOMORROW, OrderStatus.NEW, cable, 3);
        data.order("SP-90004", izmir, OrderPriority.NORMAL, TODAY, OrderStatus.DELIVERED, tv, 1);

        CustomerOrder withNote = new CustomerOrder("SP-90005", izmir, OrderPriority.NORMAL, TOMORROW,
                "Kapıya bırakın", LocalDateTime.of(2031, 5, 1, 10, 0));
        withNote.addLine(tv, 1);
        withNote.addLine(cable, 4);
        data.save(withNote);
    }

    @Test
    void ordersAreFilteredByStatusCityAndDueDateAndExpressComesFirst() {
        assertThat(mvc.get().uri("/api/orders").param("orderNo", "SP-900").param("status", "NEW")
                .param("city", "izmir").param("dueDate", TOMORROW.toString()))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items[*].orderNo").asArray()
                .containsExactly("SP-90002", "SP-90001", "SP-90005");
    }

    @Test
    void ordersCanBeFilteredByDistrict() {
        assertThat(mvc.get().uri("/api/orders").param("orderNo", "SP-900").param("district", "akhisar"))
                .bodyJson().extractingPath("$.items[*].orderNo").asArray().containsExactly("SP-90003");
    }

    @Test
    void orderDetailContainsLinesTotalsAndTurkishLabels() {
        var json = assertThat(mvc.get().uri("/api/orders/SP-90005")).hasStatusOk().bodyJson();
        json.extractingPath("$.statusLabel").isEqualTo("Yeni");
        json.extractingPath("$.customer.district").isEqualTo("Konak");
        json.extractingPath("$.lines[*].sku").asArray().containsExactly("OAT-0001", "OAT-0002");
        json.extractingPath("$.totalWeightKg").isEqualTo(13.3);
        json.extractingPath("$.totalVolumeM3").isEqualTo(0.154);
        json.extractingPath("$.note").isEqualTo("Kapıya bırakın");
    }

    @Test
    void orderNumberIsNormalized() {
        assertThat(mvc.get().uri("/api/orders/sp-90001")).hasStatusOk();
        assertThat(mvc.get().uri("/api/orders/90001"))
                .hasStatusOk().bodyJson().extractingPath("$.orderNo").isEqualTo("SP-90001");
    }

    @Test
    void unknownOrderReturns404AndInvalidStatusReturns400() {
        assertThat(mvc.get().uri("/api/orders/SP-00000"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.detail").isEqualTo("Sipariş bulunamadı: SP-00000");
        assertThat(mvc.get().uri("/api/orders").param("status", "SHIPPED"))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }
}
