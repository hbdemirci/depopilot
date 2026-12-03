package com.depopilot.server.approval;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Onay akışı ayarları ({@code depopilot.approval}).
 *
 * @param ttl                 karar verilmeyen talebin süresinin dolması (spec 10: 24 saat, simülasyon saatiyle)
 * @param expiryCheckInterval süresi dolan talepleri kapatan işin çalışma aralığı
 */
@ConfigurationProperties("depopilot.approval")
public record ApprovalProperties(Duration ttl, Duration expiryCheckInterval) {

    public ApprovalProperties {
        ttl = ttl == null ? Duration.ofHours(24) : ttl;
        expiryCheckInterval = expiryCheckInterval == null ? Duration.ofMinutes(1) : expiryCheckInterval;
        if (ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException("Onay süresi pozitif olmalı: " + ttl);
        }
    }
}
