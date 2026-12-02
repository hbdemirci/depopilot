package com.depopilot.server.mcp;

import static com.depopilot.server.security.Role.DISPATCHER;
import static com.depopilot.server.security.Role.MANAGER;

import com.depopilot.server.audit.AuditArguments;
import com.depopilot.server.mcp.McpViews.DailySummaryResult;
import com.depopilot.server.security.AccessGuard;
import com.depopilot.server.summary.DailySummaryService;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.stereotype.Component;

@Component
class SummaryTools {

    private final McpToolRunner runner;
    private final AccessGuard accessGuard;
    private final DailySummaryService summaries;

    SummaryTools(McpToolRunner runner, AccessGuard accessGuard, DailySummaryService summaries) {
        this.runner = runner;
        this.accessGuard = accessGuard;
        this.summaries = summaries;
    }

    @McpTool(name = "get_daily_summary", title = "Günün operasyon özeti",
            description = """
                    Deponun bugünkü operasyon özetini döner: bugünün tarihi ve saati, aktif siparişlerin duruma göre \
                    dağılımı, bugün ve yarın teslim edilecek aktif sipariş sayıları, teslim tarihi geçmiş (geciken) \
                    siparişler, kritik stoktaki ürün sayısı ve müsait araçlar. "Bugün durum ne?", "sabah özeti", \
                    "kaç sipariş bekliyor?" gibi genel sorularda ve bugünün tarihini öğrenmek için ilk bu tool'u \
                    kullan.""",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
                    openWorldHint = false))
    public CallToolResult getDailySummary() {
        return runner.run("get_daily_summary", AuditArguments.of(), () -> {
            accessGuard.require(MANAGER, DISPATCHER);
            return DailySummaryResult.from(summaries.today());
        });
    }
}
