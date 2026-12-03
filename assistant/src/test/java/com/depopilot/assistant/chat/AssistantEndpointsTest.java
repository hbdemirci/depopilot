package com.depopilot.assistant.chat;

import static com.depopilot.assistant.support.TestUsers.bearer;
import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.assistant.security.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** LLM profili açılmadan: uygulama açılır, sohbet 503 döner; tablo dışındaki istekler reddedilir. */
@SpringBootTest
@AutoConfigureMockMvc
class AssistantEndpointsTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void chatWithoutConfiguredModelReturns503() {
        assertThat(mvc.post().uri("/api/chat")
                .with(bearer("mudur", UserRole.MANAGER, "token-mudur"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Merhaba\"}"))
                .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .bodyJson().extractingPath("$.detail")
                .isEqualTo("Sohbet asistanı şu anda kullanılamıyor: dil modeli yapılandırılmamış.");
    }

    @Test
    void requestsOutsideTheSecurityTableAreDenied() {
        assertThat(mvc.get().uri("/api/chat").with(bearer("mudur", UserRole.MANAGER, "token-mudur")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.get().uri("/actuator/info")).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(mvc.get().uri("/actuator/health")).hasStatusOk();
    }
}
