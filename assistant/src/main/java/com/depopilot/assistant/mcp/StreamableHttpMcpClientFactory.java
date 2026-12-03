package com.depopilot.assistant.mcp;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.Implementation;
import java.time.Duration;

/**
 * Sunucunun {@code /mcp} uç noktasına Streamable HTTP ile bağlanan istemci. Token, SDK'nın HTTP istek özelleştirme
 * noktasında ({@code httpRequestCustomizer}) istemcinin ürettiği <em>her</em> isteğe eklenir: {@code initialize},
 * {@code tools/list}, {@code tools/call} ve oturum düşünce SDK'nın arka planda yaptığı yeniden başlatma. Token
 * istemciye bağlı olduğu için thread veya Reactor bağlamına taşınması gerekmez (ADR-008).
 */
public final class StreamableHttpMcpClientFactory implements McpClientFactory {

    static final Implementation CLIENT_INFO = new Implementation("depopilot-assistant", "0.1.0");
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private final McpProperties properties;

    public StreamableHttpMcpClientFactory(McpProperties properties) {
        this.properties = properties;
    }

    @Override
    public McpSyncClient create(String bearerToken) {
        String authorization = "Bearer " + bearerToken;
        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport
                .builder(properties.serverUrl())
                .endpoint(properties.endpoint())
                .connectTimeout(CONNECT_TIMEOUT)
                .httpRequestCustomizer((request, method, uri, body, context) ->
                        request.header("Authorization", authorization))
                .build();
        return McpClient.sync(transport)
                .clientInfo(CLIENT_INFO)
                .requestTimeout(properties.requestTimeout())
                .initializationTimeout(properties.initializationTimeout())
                .build();
    }
}
