package com.depopilot.server.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** dev/demo dışındaki profillerde demo yönetim endpoint'leri hiç yoktur. */
class AdminEndpointsProfileTest extends IntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void adminEndpointsDoNotExistOutsideDevAndDemoProfiles() {
        assertThat(mvc.post().uri("/api/admin/demo/reset")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().uri("/api/admin/clock")).hasStatus(HttpStatus.NOT_FOUND);
    }
}
