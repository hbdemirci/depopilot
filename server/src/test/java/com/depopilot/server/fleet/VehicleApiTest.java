package com.depopilot.server.fleet;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.support.IntegrationTest;
import com.depopilot.server.support.TestData;
import com.depopilot.server.support.WithJwtUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@WithJwtUser
class VehicleApiTest extends IntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestData data;

    @Test
    void vehiclesAreSortedByPlateAndFilterableByStatus() {
        data.vehicle("VAT 35 C 002", VehicleType.KAMYON, VehicleStatus.MAINTENANCE);
        data.vehicle("VAT 35 A 001", VehicleType.PANELVAN, VehicleStatus.AVAILABLE);

        assertThat(mvc.get().uri("/api/vehicles"))
                .bodyJson().extractingPath("$[?(@.plate =~ /VAT.*/)].plate").asArray()
                .containsExactly("VAT 35 A 001", "VAT 35 C 002");
        var json = assertThat(mvc.get().uri("/api/vehicles").param("status", "MAINTENANCE")).bodyJson();
        json.extractingPath("$[?(@.plate =~ /VAT.*/)].plate").asArray().containsExactly("VAT 35 C 002");
        json.extractingPath("$[?(@.plate =~ /VAT.*/)].statusLabel").asArray().containsExactly("Bakımda");
    }
}
