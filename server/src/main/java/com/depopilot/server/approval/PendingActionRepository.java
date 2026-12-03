package com.depopilot.server.approval;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PendingActionRepository extends JpaRepository<PendingAction, Long>,
        JpaSpecificationExecutor<PendingAction> {

    /** Karar için satırı kilitler; aynı talebe eşzamanlı iki karar verilemez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from PendingAction a where a.id = :id")
    Optional<PendingAction> findForUpdate(long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<PendingAction> findByStatusAndExpiresAtLessThanEqualOrderById(ActionStatus status, LocalDateTime now);

    long countByStatus(ActionStatus status);

    List<PendingAction> findByStatus(ActionStatus status, Pageable pageable);

    /** Payload'daki bir alana göre en yeni talep, ör. {@code ("CANCEL_ORDER", "orderId", "42")}. */
    @Query(value = """
            select * from pending_action
            where type = :type and payload ->> :key = :value
            order by id desc limit 1
            """, nativeQuery = true)
    Optional<PendingAction> findLatestByPayload(String type, String key, String value);
}
