package com.depopilot.server.approval;

import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.security.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Onay bekleyen değiştirici işlem (spec 10). Aksiyon tool'ları işlemi doğrudan yapmaz, bu kaydı oluşturur; etkiler
 * yalnızca müdür web arayüzünden (REST) onayladığında uygulanır. Karar verilmeyen talebin süresi dolar.
 */
@Entity
@Table(name = "pending_action")
public class PendingAction {

    static final int MAX_TEXT = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ActionType type;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private Map<String, Object> payload;

    @Column(nullable = false, length = MAX_TEXT)
    private String summary;

    @Column(name = "requested_by", nullable = false, length = 64)
    private String requestedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "requester_role", nullable = false, length = 16)
    private Role requesterRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "requested_via", nullable = false, length = 8)
    private AuditChannel requestedVia;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ActionStatus status;

    @Column(name = "decided_by", length = 64)
    private String decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "decision_note", length = MAX_TEXT)
    private String decisionNote;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    protected PendingAction() {
    }

    PendingAction(ActionType type, Map<String, Object> payload, String summary, Requester requester,
            LocalDateTime createdAt, Duration ttl) {
        this.type = type;
        this.payload = new LinkedHashMap<>(payload);
        this.summary = truncate(summary);
        this.requestedBy = requester.username();
        this.requesterRole = requester.role();
        this.requestedVia = requester.channel();
        this.status = ActionStatus.PENDING;
        this.createdAt = createdAt;
        this.expiresAt = createdAt.plus(ttl);
    }

    void approve(String approvedBy, LocalDateTime at, String outcome) {
        close(ActionStatus.APPROVED, approvedBy, at, outcome);
    }

    void reject(String rejectedBy, LocalDateTime at, String reason) {
        close(ActionStatus.REJECTED, rejectedBy, at, reason);
    }

    void expire(LocalDateTime at, String note) {
        close(ActionStatus.EXPIRED, null, at, note);
    }

    private void close(ActionStatus target, String by, LocalDateTime at, String note) {
        if (status != ActionStatus.PENDING) {
            throw new IllegalStateException("Talep zaten kapanmış: " + id);
        }
        this.status = target;
        this.decidedBy = by;
        this.decidedAt = at;
        this.decisionNote = truncate(note);
    }

    /** Süre {@code now} itibarıyla dolmuş mu? Süresi dolan talep artık onaylanamaz veya reddedilemez. */
    public boolean isExpiredAt(LocalDateTime now) {
        return !now.isBefore(expiresAt);
    }

    static String truncate(String text) {
        if (text == null || text.length() <= MAX_TEXT) {
            return text;
        }
        return text.substring(0, MAX_TEXT - 1) + "…";
    }

    public Long getId() {
        return id;
    }

    public ActionType getType() {
        return type;
    }

    public Map<String, Object> getPayload() {
        return Collections.unmodifiableMap(payload);
    }

    public String getSummary() {
        return summary;
    }

    public String getRequestedBy() {
        return requestedBy;
    }

    public Role getRequesterRole() {
        return requesterRole;
    }

    public AuditChannel getRequestedVia() {
        return requestedVia;
    }

    public ActionStatus getStatus() {
        return status;
    }

    public String getDecidedBy() {
        return decidedBy;
    }

    public LocalDateTime getDecidedAt() {
        return decidedAt;
    }

    public String getDecisionNote() {
        return decisionNote;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }
}
