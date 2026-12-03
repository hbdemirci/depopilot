package com.depopilot.server.approval;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Karar verilmeden süresi dolan talepleri EXPIRED olarak kapatır (spec 10.6). Süre simülasyon saatiyle ölçülür. */
@Component
class ApprovalExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ApprovalExpiryJob.class);

    private final ApprovalService approvals;

    ApprovalExpiryJob(ApprovalService approvals) {
        this.approvals = approvals;
    }

    @Scheduled(fixedDelayString = "${depopilot.approval.expiry-check-interval:PT1M}",
            initialDelayString = "${depopilot.approval.expiry-check-interval:PT1M}")
    void expireOverdue() {
        List<Long> expired = approvals.expireOverdue();
        if (!expired.isEmpty()) {
            log.info("Süresi dolan onay talepleri kapatıldı: {}", expired);
        }
    }
}
