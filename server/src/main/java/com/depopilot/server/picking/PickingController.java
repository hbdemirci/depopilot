package com.depopilot.server.picking;

import com.depopilot.server.audit.AuditArguments;
import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.audit.AuditService;
import com.depopilot.server.picking.PickingViews.CompletedTask;
import com.depopilot.server.picking.PickingViews.MyPickTasks;
import com.depopilot.server.security.AccessGuard;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Toplayıcı ekranı (spec 12 / Faz 8, {@code /picker}). MCP'deki {@code get_my_pick_tasks} ve
 * {@code complete_pick_task} ile aynı servis; yalnızca toplayıcı rolü (SecurityConfig). Görev tamamlama durumu
 * değiştirdiği için audit'e yazılır.
 */
@RestController
@RequestMapping("/api/picking")
class PickingController {

    static final String COMPLETE_ACTION = "POST /api/picking/tasks/{id}/complete";
    static final int MAX_TASKS = 50;

    private final PickingService picking;
    private final AccessGuard accessGuard;
    private final AuditService audit;

    PickingController(PickingService picking, AccessGuard accessGuard, AuditService audit) {
        this.picking = picking;
        this.accessGuard = accessGuard;
        this.audit = audit;
    }

    /** Bitmemiş listeler ve sıradaki bekleyen görevler (optimize edilmiş sırayla). */
    @GetMapping("/my-tasks")
    MyPickTasks myTasks(@RequestParam(defaultValue = "20") int limit) {
        if (limit < 1 || limit > MAX_TASKS) {
            throw new IllegalArgumentException("limit 1 ile %d arasında olmalı.".formatted(MAX_TASKS));
        }
        return picking.myTasks(accessGuard.currentUser(), limit);
    }

    /** "Toplandı": raftan düşer, sipariş ilerler; sonuçta sıradaki görev gelir. */
    @PostMapping("/tasks/{id}/complete")
    CompletedTask complete(@PathVariable long id) {
        return audit.audited(AuditChannel.REST, COMPLETE_ACTION, AuditArguments.of("taskId", id),
                () -> picking.complete(id, accessGuard.currentUser()));
    }
}
