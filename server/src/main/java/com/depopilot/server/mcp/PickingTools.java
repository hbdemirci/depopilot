package com.depopilot.server.mcp;

import static com.depopilot.server.security.Role.PICKER;

import com.depopilot.server.audit.AuditArguments;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.mcp.McpViews.CompletedTaskResult;
import com.depopilot.server.mcp.McpViews.MyPickTasksResult;
import com.depopilot.server.picking.PickingService;
import com.depopilot.server.security.AccessGuard;
import com.depopilot.server.security.CurrentUser;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/** Toplayıcı tool'ları: yalnızca giriş yapan toplayıcıya atanmış görevler görülür ve tamamlanır. */
@Component
class PickingTools {

    private final McpToolRunner runner;
    private final AccessGuard accessGuard;
    private final PickingService picking;

    PickingTools(McpToolRunner runner, AccessGuard accessGuard, PickingService picking) {
        this.runner = runner;
        this.accessGuard = accessGuard;
        this.picking = picking;
    }

    @McpTool(name = "get_my_pick_tasks", title = "Toplama görevlerim",
            description = """
                    Giriş yapan toplayıcıya atanmış bitmemiş toplama listelerini ve sıradaki bekleyen görevleri \
                    döner. Görevler depoda en kısa yürüyüşü veren sırayla (sequence) gelir; bu sırayı değiştirme. \
                    Her görev: hangi raftan (location), hangi üründen (sku), kaç adet, hangi sipariş için. \
                    "Sıradaki görevim ne?", "bugün ne toplayacağım?" gibi sorularda kullan. En fazla 20 görev \
                    döner; toplam bekleyen sayısı totalTodo alanındadır.""",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
                    openWorldHint = false))
    public CallToolResult getMyPickTasks() {
        return runner.run("get_my_pick_tasks", AuditArguments.of(), () -> {
            CurrentUser user = accessGuard.require(PICKER);
            return MyPickTasksResult.from(picking.myTasks(user, McpToolRunner.MAX_ITEMS));
        });
    }

    @McpTool(name = "complete_pick_task", title = "Toplama görevini tamamla",
            description = """
                    Toplayıcının ürünü raftan aldığını kaydeder: görev tamamlanır, raftan düşülür (PICK stok \
                    hareketi), sipariş ilk görevde "Toplanıyor", son görevde "Toplandı" olur. Yalnızca toplayıcı \
                    ürünü aldığını söylediğinde ("aldım", "C-07-3 tamam", "görev 15 bitti") ve görev kendisine \
                    atanmışsa kullan; taskId'yi get_my_pick_tasks sonucundan al, tahmin etme. Sonuçta sıradaki \
                    görev (next) gelir. Raftaki stok yetmezse görev tamamlanmaz; toplayıcıya müdüre bildirmesini \
                    söyle.""",
            annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = false,
                    openWorldHint = false))
    public CallToolResult completePickTask(
            @McpToolParam(description = "Görev kimliği (get_my_pick_tasks sonucundaki taskId), ör. 15") Long taskId) {
        return runner.run("complete_pick_task", AuditArguments.of("taskId", taskId), () -> {
            CurrentUser user = accessGuard.require(PICKER);
            if (taskId == null) {
                throw new InvalidInputException("'taskId' boş olamaz.");
            }
            return CompletedTaskResult.from(picking.complete(taskId, user));
        });
    }
}
