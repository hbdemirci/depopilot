package com.depopilot.assistant.mcp;

import io.modelcontextprotocol.client.McpSyncClient;

/** Verilen kullanıcı token'ına bağlı, henüz başlatılmamış bir MCP istemcisi üretir. */
@FunctionalInterface
public interface McpClientFactory {

    McpSyncClient create(String bearerToken);
}
