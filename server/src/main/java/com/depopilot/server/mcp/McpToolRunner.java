package com.depopilot.server.mcp;

import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.audit.AuditService;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.security.AccessDeniedException;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.time.Duration;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tool ve resource gövdelerini çalıştırır, sonucu kompakt JSON'a çevirir ve her çağrıyı audit'e yazar
 * (kullanıcı, rol, maskelenmiş argümanlar, başarı, süre). Bilinen hatalar (bulunamadı, geçersiz girdi, yetki)
 * Türkçe mesajlı {@code isError} sonucuna dönüşür; beklenmeyen hatalar loglanır ve modele ayrıntı sızdırılmaz.
 */
@Component
public class McpToolRunner {

    /** Liste dönen tool'ların en fazla döndürdüğü kayıt sayısı. */
    public static final int MAX_ITEMS = 20;

    static final String UNEXPECTED_ERROR =
            "İşlem sırasında beklenmeyen bir hata oluştu. Lütfen daha sonra tekrar deneyin.";

    /** Resource okumaları audit'te bu önekle ayrılır, ör. {@code resource:depo://layout}. */
    static final String RESOURCE_PREFIX = "resource:";

    private static final Logger log = LoggerFactory.getLogger(McpToolRunner.class);

    private final JsonMapper json;
    private final AuditService audit;

    public McpToolRunner(JsonMapper jsonMapper, AuditService audit) {
        this.json = jsonMapper.rebuild()
                .changeDefaultPropertyInclusion(incl -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
                .build();
        this.audit = audit;
    }

    /**
     * @param arguments audit için tool argümanları ({@code AuditArguments.of(...)}); maskelenerek yazılır
     */
    public CallToolResult run(String toolName, Map<String, ?> arguments, Supplier<?> body) {
        long start = System.nanoTime();
        String error = null;
        CallToolResult result;
        try {
            result = CallToolResult.builder().addTextContent(toJson(body.get())).build();
        } catch (NotFoundException | InvalidInputException | AccessDeniedException e) {
            error = e.getMessage();
            result = error(error);
        } catch (RuntimeException e) {
            error = unexpected(toolName, e);
            result = error(UNEXPECTED_ERROR);
        }
        audit.record(AuditChannel.MCP, toolName, arguments, error, Duration.ofNanos(System.nanoTime() - start));
        return result;
    }

    /**
     * Resource gövdesi. Hata MCP protokol hatası olarak döner: bilinen hatalar Türkçe mesajıyla yeniden fırlatılır,
     * beklenmeyenler genel mesajla.
     */
    public String resource(String uri, Supplier<?> body) {
        long start = System.nanoTime();
        String error = null;
        try {
            return toJson(body.get());
        } catch (NotFoundException | InvalidInputException | AccessDeniedException e) {
            error = e.getMessage();
            throw e;
        } catch (RuntimeException e) {
            error = unexpected(RESOURCE_PREFIX + uri, e);
            throw new IllegalStateException(UNEXPECTED_ERROR);
        } finally {
            audit.record(AuditChannel.MCP, RESOURCE_PREFIX + uri, Map.of(), error,
                    Duration.ofNanos(System.nanoTime() - start));
        }
    }

    public String toJson(Object value) {
        return json.writeValueAsString(value);
    }

    public static CallToolResult error(String message) {
        return CallToolResult.builder().isError(true).addTextContent(message).build();
    }

    private static String unexpected(String action, RuntimeException e) {
        // Argümanlar kişisel veri içerebilir; yalnızca işlem adı ve hata loglanır.
        log.error("MCP '{}' beklenmeyen bir hatayla sonlandı", action, e);
        return UNEXPECTED_ERROR + " (" + e.getClass().getSimpleName() + ")";
    }
}
