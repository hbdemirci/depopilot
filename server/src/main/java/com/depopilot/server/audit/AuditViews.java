package com.depopilot.server.audit;

import com.depopilot.server.security.Role;
import java.time.LocalDateTime;
import java.util.Map;

public final class AuditViews {

    private AuditViews() {
    }

    public record AuditEntry(Long id, LocalDateTime createdAt, String username, Role role, String roleLabel,
            AuditChannel channel, String action, Map<String, Object> arguments, boolean success, String errorMessage,
            long durationMs) {

        static AuditEntry from(AuditLog a) {
            return new AuditEntry(a.getId(), a.getCreatedAt(), a.getUsername(), a.getRole(),
                    a.getRole() != null ? a.getRole().label() : null, a.getChannel(), a.getAction(), a.getArguments(),
                    a.isSuccess(), a.getErrorMessage(), a.getDurationMs());
        }
    }
}
