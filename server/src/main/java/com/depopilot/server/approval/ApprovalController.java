package com.depopilot.server.approval;

import com.depopilot.server.approval.ApprovalViews.ApprovalView;
import com.depopilot.server.approval.ApprovalViews.RejectRequest;
import com.depopilot.server.audit.AuditArguments;
import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.audit.AuditService;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.security.AccessGuard;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Onay talepleri (spec 10). Yalnızca MANAGER (SecurityConfig). Onay ve red, sonucu ne olursa olsun audit'e REST
 * kanalıyla yazılır.
 */
@RestController
@RequestMapping("/api/approvals")
class ApprovalController {

    static final String APPROVE_ACTION = "POST /api/approvals/{id}/approve";
    static final String REJECT_ACTION = "POST /api/approvals/{id}/reject";

    private final ApprovalService approvals;
    private final AccessGuard accessGuard;
    private final AuditService audit;

    ApprovalController(ApprovalService approvals, AccessGuard accessGuard, AuditService audit) {
        this.approvals = approvals;
        this.accessGuard = accessGuard;
        this.audit = audit;
    }

    /** En yeni önce. Ör. {@code ?status=PENDING}. */
    @GetMapping
    PageResponse<ApprovalView> list(@RequestParam(required = false) ActionStatus status,
            @RequestParam(required = false) ActionType type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) int size) {
        return approvals.list(status, type, page, size);
    }

    @GetMapping("/{id}")
    ApprovalView get(@PathVariable long id) {
        return approvals.get(id);
    }

    @PostMapping("/{id}/approve")
    ApprovalView approve(@PathVariable long id) {
        return audit.audited(AuditChannel.REST, APPROVE_ACTION, AuditArguments.of("id", id),
                () -> approvals.approve(id, accessGuard.currentUser()));
    }

    @PostMapping("/{id}/reject")
    ApprovalView reject(@PathVariable long id, @Valid @RequestBody RejectRequest body) {
        return audit.audited(AuditChannel.REST, REJECT_ACTION, AuditArguments.of("id", id, "reason", body.reason()),
                () -> approvals.reject(id, accessGuard.currentUser(), body.reason()));
    }
}
