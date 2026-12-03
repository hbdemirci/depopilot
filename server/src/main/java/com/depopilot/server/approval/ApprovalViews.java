package com.depopilot.server.approval;

import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.security.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class ApprovalViews {

    private ApprovalViews() {
    }

    /**
     * Onay talebi. {@code summary} sunucunun ürettiği Türkçe özettir; {@code payload} talep edenin girdiği gerekçe
     * gibi serbest metin içerebilir (web arayüzü metin olarak gösterir).
     */
    public record ApprovalView(Long id, ActionType type, String typeLabel, ActionStatus status, String statusLabel,
            String summary, Map<String, Object> payload, String requestedBy, Role requesterRole,
            String requesterRoleLabel, AuditChannel requestedVia, LocalDateTime createdAt, LocalDateTime expiresAt,
            String decidedBy, LocalDateTime decidedAt, String decisionNote) {

        public static ApprovalView from(PendingAction a) {
            return new ApprovalView(a.getId(), a.getType(), a.getType().label(), a.getStatus(),
                    a.getStatus().label(), a.getSummary(), a.getPayload(), a.getRequestedBy(), a.getRequesterRole(),
                    a.getRequesterRole().label(), a.getRequestedVia(), a.getCreatedAt(), a.getExpiresAt(),
                    a.getDecidedBy(), a.getDecidedAt(), a.getDecisionNote());
        }
    }

    /** Bekleyen taleplerin sayısı ve en yenilerden birkaçı (günün özeti için). */
    public record PendingOverview(long count, List<ApprovalView> latest) {
    }

    /** Red gövdesi; gerekçe zorunludur (spec 10). */
    public record RejectRequest(
            @NotBlank(message = "Red gerekçesi boş olamaz.")
            @Size(max = 300, message = "Red gerekçesi en fazla 300 karakter olabilir.") String reason) {
    }
}
