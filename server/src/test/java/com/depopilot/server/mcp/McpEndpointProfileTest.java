package com.depopilot.server.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** Kimlik doğrulama gelene kadar (Faz 5) MCP uç noktası yalnızca {@code local} profilinde vardır. */
class McpEndpointProfileTest extends IntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void mcpEndpointIsDisabledOutsideLocalProfile() {
        assertThat(mvc.post().uri("/mcp").contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .content("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }
}
