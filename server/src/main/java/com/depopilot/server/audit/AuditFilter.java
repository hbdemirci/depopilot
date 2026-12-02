package com.depopilot.server.audit;

/** Audit listesi filtresi; boş alanlar filtre uygulamaz. {@code action} tam eşleşir (ör. find_product). */
public record AuditFilter(String username, AuditChannel channel, String action, Boolean success) {
}
