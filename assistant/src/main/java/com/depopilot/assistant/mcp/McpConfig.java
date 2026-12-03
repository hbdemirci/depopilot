package com.depopilot.assistant.mcp;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Kullanıcı başına MCP oturumları (ADR-008). Uygulama açılırken sunucuya bağlanılmaz; oturum ilk istekte açılır. */
@Configuration(proxyBeanMethods = false)
class McpConfig {

    @Bean
    McpClientFactory mcpClientFactory(McpProperties properties) {
        return new StreamableHttpMcpClientFactory(properties);
    }

    @Bean
    UserMcpSessions userMcpSessions(McpClientFactory clients, McpProperties properties, Clock clock, JsonMapper json) {
        return new UserMcpSessions(clients, properties, clock, json);
    }
}
