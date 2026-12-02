package com.depopilot.server.mcp;

import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.security.AccessDeniedException;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tool gövdesini çalıştırıp sonucu kompakt JSON'a çevirir. Bilinen hatalar (bulunamadı, geçersiz girdi, yetki)
 * Türkçe mesajlı {@code isError} sonucuna dönüşür; beklenmeyen hatalar loglanır ve modele ayrıntı sızdırılmaz.
 * Faz 5'te audit kaydı da buradan yazılacak.
 */
@Component
public class McpToolRunner {

    /** Liste dönen tool'ların en fazla döndürdüğü kayıt sayısı. */
    public static final int MAX_ITEMS = 20;

    static final String UNEXPECTED_ERROR =
            "İşlem sırasında beklenmeyen bir hata oluştu. Lütfen daha sonra tekrar deneyin.";

    private static final Logger log = LoggerFactory.getLogger(McpToolRunner.class);

    private final JsonMapper json;

    public McpToolRunner(JsonMapper jsonMapper) {
        this.json = jsonMapper.rebuild()
                .changeDefaultPropertyInclusion(incl -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
                .build();
    }

    public CallToolResult run(String toolName, Supplier<?> body) {
        try {
            return CallToolResult.builder().addTextContent(toJson(body.get())).build();
        } catch (NotFoundException | InvalidInputException | AccessDeniedException e) {
            return error(e.getMessage());
        } catch (RuntimeException e) {
            // Argümanlar kişisel veri içerebilir; yalnızca tool adı ve hata loglanır.
            log.error("MCP tool '{}' beklenmeyen bir hatayla sonlandı", toolName, e);
            return error(UNEXPECTED_ERROR);
        }
    }

    public String toJson(Object value) {
        return json.writeValueAsString(value);
    }

    public static CallToolResult error(String message) {
        return CallToolResult.builder().isError(true).addTextContent(message).build();
    }
}
