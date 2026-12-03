package com.depopilot.assistant.support;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.Wrapper;
import org.apache.catalina.startup.Tomcat;
import org.jspecify.annotations.Nullable;

/**
 * Asistan testleri için gömülü Tomcat üzerinde gerçek bir MCP sunucusu (SDK'nın Streamable HTTP servlet'i). Gelen her
 * HTTP isteğinin {@code Authorization} başlığını kaydeder; başlıksız istekleri ve {@link #REJECTED_TOKEN}'ı 401 ile
 * reddeder (sunucunun token'ı reddetmesi).
 */
public final class FakeMcpServer implements AutoCloseable {

    public static final String REJECTED_TOKEN = "rejected-token";
    public static final String INSTRUCTIONS = "Sahte sunucu talimatı: yalnızca tool sonuçlarını aktar.";

    private final Tomcat tomcat;
    private final McpSyncServer server;
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private final List<String> calledTools = new CopyOnWriteArrayList<>();

    /**
     * Sunucuya gelen bir HTTP isteği.
     *
     * @param sessionId {@code Mcp-Session-Id} başlığı ({@code initialize} isteğinde yok)
     * @param authorization {@code Authorization} başlığı (yoksa boş metin)
     */
    public record RecordedRequest(String method, @Nullable String sessionId, String authorization) {
    }

    private FakeMcpServer(List<SyncToolSpecification> tools) throws IOException, LifecycleException {
        HttpServletStreamableServerTransportProvider transport = HttpServletStreamableServerTransportProvider.builder()
                .jsonMapper(McpJsonDefaults.getMapper())
                .mcpEndpoint("/mcp")
                .build();
        List<SyncToolSpecification> recorded = tools.stream()
                .map(spec -> new SyncToolSpecification(spec.tool(), (exchange, request) -> {
                    calledTools.add(request.name());
                    return spec.callHandler().apply(exchange, request);
                }))
                .toList();
        this.server = McpServer.sync(transport)
                .serverInfo("fake-depopilot", "0.0.1")
                .instructions(INSTRUCTIONS)
                .capabilities(ServerCapabilities.builder().tools(true).build())
                .tools(recorded)
                .build();

        Path baseDir = Files.createTempDirectory("fake-mcp");
        this.tomcat = new Tomcat();
        tomcat.setBaseDir(baseDir.toString());
        tomcat.setPort(0);
        tomcat.getConnector();
        Context context = tomcat.addContext("", baseDir.toString());
        Wrapper wrapper = Tomcat.addServlet(context, "mcp", new AuthorizationRecordingServlet(transport));
        wrapper.setAsyncSupported(true);
        context.addServletMappingDecoded("/mcp", "mcp");
        tomcat.start();
    }

    public static FakeMcpServer start(SyncToolSpecification... tools) {
        try {
            return new FakeMcpServer(List.of(tools));
        } catch (IOException | LifecycleException e) {
            throw new IllegalStateException("Sahte MCP sunucusu başlatılamadı", e);
        }
    }

    /** Argümanları alıp metin (genellikle JSON) döndüren tool. */
    public static SyncToolSpecification tool(String name, Function<Map<String, Object>, String> handler) {
        Tool tool = Tool.builder()
                .name(name)
                .description(name + " açıklaması")
                .inputSchema(Map.of("type", "object", "properties", Map.of()))
                .build();
        return new SyncToolSpecification(tool, (exchange, request) -> CallToolResult.builder()
                .addTextContent(handler.apply(request.arguments() == null ? Map.of() : request.arguments()))
                .build());
    }

    /** Sunucunun yetki veya doğrulama hatası gibi {@code isError} döndüren tool. */
    public static SyncToolSpecification failingTool(String name, String message) {
        Tool tool = Tool.builder()
                .name(name)
                .description(name + " açıklaması")
                .inputSchema(Map.of("type", "object", "properties", Map.of()))
                .build();
        return new SyncToolSpecification(tool, (exchange, request) -> CallToolResult.builder()
                .addTextContent(message)
                .isError(true)
                .build());
    }

    public String url() {
        return "http://localhost:" + tomcat.getConnector().getLocalPort();
    }

    public List<RecordedRequest> requests() {
        return List.copyOf(requests);
    }

    /** Sunucuya gelen tüm HTTP isteklerinin {@code Authorization} başlıkları (başlıksızsa boş metin). */
    public List<String> authorizationHeaders() {
        return requests.stream().map(RecordedRequest::authorization).toList();
    }

    public List<String> calledTools() {
        return List.copyOf(calledTools);
    }

    public void reset() {
        requests.clear();
        calledTools.clear();
    }

    @Override
    public void close() {
        try {
            server.closeGracefully();
        } finally {
            try {
                tomcat.stop();
                tomcat.destroy();
            } catch (LifecycleException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private final class AuthorizationRecordingServlet extends HttpServlet {

        private final HttpServletStreamableServerTransportProvider delegate;

        AuthorizationRecordingServlet(HttpServletStreamableServerTransportProvider delegate) {
            this.delegate = delegate;
        }

        @Override
        public void init(ServletConfig config) throws ServletException {
            super.init(config);
            delegate.init(config);
        }

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            String authorization = request.getHeader("Authorization");
            requests.add(new RecordedRequest(request.getMethod(), request.getHeader("Mcp-Session-Id"),
                    authorization == null ? "" : authorization));
            if (authorization == null || authorization.equals("Bearer " + REJECTED_TOKEN)) {
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
            delegate.service((ServletRequest) request, (ServletResponse) response);
        }
    }
}
