package com.depopilot.server.audit;

import com.depopilot.server.audit.AuditViews.AuditEntry;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.security.AccessGuard;
import com.depopilot.server.security.CurrentUser;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Audit kaydı yazma ve sorgulama. Kayıt kendi transaction'ında yazılır ({@code REQUIRES_NEW}): işlem geri alınsa da
 * denemenin izi kalır. Audit yazılamazsa işlem engellenmez, hata loglanır (argümanlar loglanmaz).
 */
@Service
public class AuditService {

    /** Oturum olmadan gelen kayıtlarda kullanıcı adı. */
    static final String ANONYMOUS = "anonim";

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    private static final int MAX_ERROR_LENGTH = 500;

    private final AuditLogRepository logs;
    private final AccessGuard accessGuard;
    private final Clock clock;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    public AuditService(AuditLogRepository logs, AccessGuard accessGuard, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.logs = logs;
        this.accessGuard = accessGuard;
        this.clock = clock;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.writeTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    /**
     * İsteği yapan kullanıcı adına bir kayıt yazar.
     *
     * @param errorMessage başarısızsa kullanıcıya dönen (Türkçe) mesaj; başarılıysa {@code null}
     */
    public void record(AuditChannel channel, String action, Map<String, ?> arguments, String errorMessage,
            Duration duration) {
        CurrentUser user = accessGuard.findCurrentUser().orElse(null);
        AuditLog entry = new AuditLog(user != null ? user.username() : ANONYMOUS, user != null ? user.role() : null,
                channel, action, AuditArguments.mask(arguments), errorMessage == null, truncate(errorMessage),
                Math.max(0, duration.toMillis()), LocalDateTime.now(clock));
        try {
            writeTx.executeWithoutResult(status -> logs.save(entry));
        } catch (RuntimeException e) {
            log.error("Audit kaydı yazılamadı: kanal={}, işlem={}", channel, action, e);
        }
    }

    public PageResponse<AuditEntry> search(AuditFilter filter, int page, int size) {
        return readTx.execute(status -> PageResponse.of(
                logs.findAll(AuditSpecifications.matching(filter), Paging.of(page, size, NEWEST_FIRST)),
                AuditEntry::from));
    }

    private static String truncate(String message) {
        if (message == null || message.length() <= MAX_ERROR_LENGTH) {
            return message;
        }
        return message.substring(0, MAX_ERROR_LENGTH - 1) + "…";
    }
}
