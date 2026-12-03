package com.depopilot.assistant.mcp;

import io.modelcontextprotocol.client.McpSyncClient;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.ToolCallback;

/**
 * Bir kullanıcının (token'ının) başlatılmış MCP oturumu: istemci, sunucunun bu kullanıcıya listelediği tool'lar ve
 * sunucunun model için yazdığı talimatlar ({@code initialize} sonucundaki {@code instructions}).
 */
public record McpSession(McpSyncClient client, List<ToolCallback> tools, @Nullable String serverInstructions) {

    public McpSession {
        tools = List.copyOf(tools);
    }
}
