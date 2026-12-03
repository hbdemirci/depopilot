package com.depopilot.server.approval;

import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.Role;
import java.util.Objects;

/** Talebi oluşturan kullanıcı ve talebin geldiği kanal. */
public record Requester(String username, Role role, AuditChannel channel) {

    public Requester {
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(channel, "channel");
    }

    /** MCP tool'u üzerinden, giriş yapmış kullanıcı adına. */
    public static Requester mcp(CurrentUser user) {
        return new Requester(user.username(), user.role(), AuditChannel.MCP);
    }
}
