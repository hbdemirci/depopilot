package com.depopilot.server.customer;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.support.IntegrationTest;
import com.depopilot.server.support.TestData;
import com.depopilot.server.support.WithJwtUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@WithJwtUser
class CustomerApiTest extends IntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestData data;

    @Test
    void customersCanBeFilteredByCityAndDistrictIgnoringTurkishCase() {
        data.customer("CAT Ayşe Yılmaz", "İzmir", "Karşıyaka");
        data.customer("CAT Mehmet Demir", "İzmir", "Bornova");
        data.customer("CAT Fatma Kaya", "Manisa", "Şehzadeler");

        assertThat(mvc.get().uri("/api/customers").param("q", "cat").param("city", "izmir"))
                .bodyJson().extractingPath("$.items[*].name").asArray()
                .containsExactly("CAT Mehmet Demir", "CAT Ayşe Yılmaz");
        assertThat(mvc.get().uri("/api/customers").param("q", "cat").param("district", "karsiyaka"))
                .bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("CAT Ayşe Yılmaz");
    }

    @Test
    void getByIdAndNotFound() {
        Customer c = data.customer("CAT Ali Can", "Aydın", "Efeler");
        assertThat(mvc.get().uri("/api/customers/{id}", c.getId()))
                .hasStatusOk().bodyJson().extractingPath("$.city").isEqualTo("Aydın");
        assertThat(mvc.get().uri("/api/customers/{id}", 999_999))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.detail").isEqualTo("Müşteri bulunamadı: 999999");
    }
}
