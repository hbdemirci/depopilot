package com.depopilot.server.audit;

import com.depopilot.server.audit.AuditViews.AuditEntry;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Audit kayıtları, en yeni önce. Yalnızca MANAGER (SecurityConfig). */
@RestController
@RequestMapping("/api/audit")
class AuditController {

    private final AuditService audit;

    AuditController(AuditService audit) {
        this.audit = audit;
    }

    @GetMapping
    PageResponse<AuditEntry> search(@RequestParam(required = false) String username,
            @RequestParam(required = false) AuditChannel channel,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Boolean success,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) int size) {
        return audit.search(new AuditFilter(username, channel, action, success), page, size);
    }
}
