package com.depopilot.assistant.mcp;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bir MCP tool'unu Spring AI {@link ToolCallback}'ine uyarlar; çağrı kullanıcının kendi MCP istemcisinden, yani kendi
 * token'ıyla gider.
 *
 * <p>Spring AI'ın {@code SyncMcpToolCallback}'i yerine kullanılır, çünkü: sunucunun Türkçe hata mesajını
 * ({@code isError}) modele düz ve okunur biçimde ({@code {"error": "..."}}) vermek; protokol hatasında (ör. geçersiz
 * argüman) sohbeti düşürmek yerine modelin düzeltmesine izin vermek; ağ ve yetki hatalarını ise sohbeti durduran
 * {@link McpConnectionException} / {@link McpAuthorizationException} olarak yükseltmek. Tool adları sunucudaki
 * adlarıyla aynen kalır (önek yok).
 */
public final class McpToolCallback implements ToolCallback {

    private static final Logger log = LoggerFactory.getLogger(McpToolCallback.class);
    private static final TypeReference<Map<String, Object>> ARGUMENTS = new TypeReference<>() {
    };

    private final McpSyncClient client;
    private final Tool tool;
    private final ToolDefinition definition;
    private final JsonMapper json;

    public McpToolCallback(McpSyncClient client, Tool tool, JsonMapper json) {
        this.client = client;
        this.tool = tool;
        this.definition = McpToolUtils.createToolDefinition(tool.name(), tool);
        this.json = json;
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return definition;
    }

    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    @Override
    public String call(String toolInput, @Nullable ToolContext toolContext) {
        Map<String, Object> arguments;
        try {
            arguments = toolInput == null || toolInput.isBlank() ? Map.of() : json.readValue(toolInput, ARGUMENTS);
        } catch (JacksonException e) {
            return error("Tool argümanları geçerli bir JSON nesnesi değil.");
        }
        long started = System.nanoTime();
        CallToolResult result;
        try {
            result = callTool(arguments);
        } catch (McpError e) {
            // JSON-RPC düzeyinde hata (bilinmeyen tool, şemaya uymayan argüman): model düzeltebilir.
            return error(e.getMessage());
        }
        String text = text(result);
        boolean failed = Boolean.TRUE.equals(result.isError());
        if (log.isDebugEnabled()) {
            log.debug("MCP tool {} {} ({} ms)", tool.name(), failed ? "hata döndü" : "tamamlandı",
                    (System.nanoTime() - started) / 1_000_000);
        }
        return failed ? error(text) : text;
    }

    private CallToolResult callTool(Map<String, Object> arguments) {
        CallToolRequest request = new CallToolRequest(tool.name(), arguments);
        try {
            return client.callTool(request);
        } catch (McpError e) {
            throw e;
        } catch (RuntimeException e) {
            if (!McpFailures.isSessionLost(e)) {
                throw McpFailures.translate(e);
            }
        }
        // Sunucu yeniden başladı: SDK oturumu aynı token'la yeniden kurar; isteği bir kez tekrarla.
        try {
            return client.callTool(request);
        } catch (McpError e) {
            throw e;
        } catch (RuntimeException e) {
            throw McpFailures.translate(e);
        }
    }

    private static String text(CallToolResult result) {
        if (result.content() == null) {
            return "";
        }
        return result.content().stream()
                .filter(TextContent.class::isInstance)
                .map(c -> ((TextContent) c).text())
                .collect(Collectors.joining("\n"));
    }

    private String error(String message) {
        String text = message == null || message.isBlank() ? "Tool çağrısı başarısız oldu." : message;
        return json.writeValueAsString(Map.of("error", text));
    }
}
