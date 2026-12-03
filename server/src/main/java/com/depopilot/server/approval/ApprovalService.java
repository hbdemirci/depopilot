package com.depopilot.server.approval;

import com.depopilot.server.approval.ApprovalViews.ApprovalView;
import com.depopilot.server.approval.ApprovalViews.PendingOverview;
import com.depopilot.server.common.ConflictException;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.common.TextSearch;
import com.depopilot.server.security.CurrentUser;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Onay talepleri üzerindeki kararlar (spec 10): listeleme, onay, red ve süresi dolanların kapatılması. Onay ve red
 * yalnızca REST üzerinden ve MANAGER rolüyle gelir (SecurityConfig); MCP'de onay tool'u yoktur.
 *
 * <p>Onay, talebin satırını kilitler ve türün {@link ActionHandler}'ını aynı transaction'da çalıştırır. İşleyici
 * çakışma bulursa ({@link ConflictException}) her şey geri alınır ve talep beklemede kalır. Süresi dolmuş talep
 * onaylanamaz: karar anında EXPIRED olarak kapatılır ve çakışma döner.
 */
@Service
public class ApprovalService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final PendingActionRepository actions;
    private final ApprovalRequests requests;
    private final Map<ActionType, ActionHandler<?>> handlers = new EnumMap<>(ActionType.class);
    private final ApprovalProperties properties;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final TransactionTemplate readTx;

    public ApprovalService(PendingActionRepository actions, ApprovalRequests requests,
            List<ActionHandler<?>> handlerBeans, ApprovalProperties properties, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.actions = actions;
        this.requests = requests;
        for (ActionHandler<?> handler : handlerBeans) {
            if (handlers.put(handler.type(), handler) != null) {
                throw new IllegalStateException("Aynı talep türü için birden fazla işleyici: " + handler.type());
            }
        }
        Set<ActionType> missing = EnumSet.allOf(ActionType.class);
        missing.removeAll(handlers.keySet());
        if (!missing.isEmpty()) {
            throw new IllegalStateException("İşleyicisi olmayan talep türleri: " + missing);
        }
        this.properties = properties;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    // ------------------------------------------------------------------ sorgulama

    public PageResponse<ApprovalView> list(ActionStatus status, ActionType type, int page, int size) {
        Specification<PendingAction> spec = (root, query, cb) -> cb.conjunction();
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (type != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("type"), type));
        }
        Specification<PendingAction> filter = spec;
        return readTx.execute(s -> PageResponse.of(actions.findAll(filter, Paging.of(page, size, NEWEST_FIRST)),
                ApprovalView::from));
    }

    public ApprovalView get(long id) {
        return readTx.execute(s -> ApprovalView.from(actions.findById(id).orElseThrow(() -> notFound(id))));
    }

    /** Bekleyen talep sayısı ve en yeni {@code limit} tanesi. */
    public PendingOverview pendingOverview(int limit) {
        return readTx.execute(s -> new PendingOverview(actions.countByStatus(ActionStatus.PENDING),
                actions.findByStatus(ActionStatus.PENDING, PageRequest.of(0, limit, NEWEST_FIRST)).stream()
                        .map(ApprovalView::from).toList()));
    }

    // ------------------------------------------------------------------ kararlar

    /** Talebi onaylar ve etkilerini uygular; sonuç notu {@code decisionNote} alanındadır. */
    public ApprovalView approve(long id, CurrentUser manager) {
        Decision decision = tx.execute(s -> {
            PendingAction action = lockPending(id);
            LocalDateTime now = LocalDateTime.now(clock);
            if (action.isExpiredAt(now)) {
                expire(action, now);
                return Decision.expired();
            }
            String outcome = applyApproval(handler(action.getType()), action, manager.username());
            action.approve(manager.username(), now, outcome);
            return Decision.of(ApprovalView.from(action));
        });
        if (decision.view() == null) {
            throw expiredConflict(id, "onaylanamaz");
        }
        return decision.view();
    }

    /** Talebi gerekçesiyle reddeder; hiçbir etki uygulanmaz (plan önerisi REJECTED olur). */
    public ApprovalView reject(long id, CurrentUser manager, String reason) {
        if (!TextSearch.hasText(reason)) {
            throw new InvalidInputException("Red gerekçesi boş olamaz.");
        }
        Decision decision = tx.execute(s -> {
            PendingAction action = lockPending(id);
            LocalDateTime now = LocalDateTime.now(clock);
            if (action.isExpiredAt(now)) {
                expire(action, now);
                return Decision.expired();
            }
            notifyClosed(handler(action.getType()), action, ActionStatus.REJECTED);
            action.reject(manager.username(), now, reason.trim());
            return Decision.of(ApprovalView.from(action));
        });
        if (decision.view() == null) {
            throw expiredConflict(id, "reddedilemez");
        }
        return decision.view();
    }

    /** Süresi dolan bekleyen talepleri EXPIRED olarak kapatır (zamanlanmış iş). */
    public List<Long> expireOverdue() {
        return tx.execute(s -> {
            LocalDateTime now = LocalDateTime.now(clock);
            List<Long> expired = new ArrayList<>();
            for (PendingAction action : actions.findByStatusAndExpiresAtLessThanEqualOrderById(ActionStatus.PENDING,
                    now)) {
                expire(action, now);
                expired.add(action.getId());
            }
            return expired;
        });
    }

    private PendingAction lockPending(long id) {
        PendingAction action = actions.findForUpdate(id).orElseThrow(() -> notFound(id));
        if (action.getStatus() != ActionStatus.PENDING) {
            throw new ConflictException("Talep #%d zaten karara bağlanmış: %s.".formatted(id,
                    action.getStatus().label()));
        }
        return action;
    }

    private void expire(PendingAction action, LocalDateTime now) {
        notifyClosed(handler(action.getType()), action, ActionStatus.EXPIRED);
        action.expire(now, "%d saat içinde karar verilmediği için süresi doldu.".formatted(
                properties.ttl().toHours()));
    }

    private <P> String applyApproval(ActionHandler<P> handler, PendingAction action, String approvedBy) {
        return handler.approve(requests.payload(action, handler.payloadType()), action, approvedBy);
    }

    private <P> void notifyClosed(ActionHandler<P> handler, PendingAction action, ActionStatus status) {
        handler.closed(requests.payload(action, handler.payloadType()), action, status);
    }

    private ActionHandler<?> handler(ActionType type) {
        return handlers.get(type);
    }

    private static NotFoundException notFound(long id) {
        return new NotFoundException("Onay talebi bulunamadı: " + id);
    }

    private ConflictException expiredConflict(long id, String verb) {
        return new ConflictException("Talep #%d %s: %d saat içinde karar verilmediği için süresi doldu."
                .formatted(id, verb, properties.ttl().toHours()));
    }

    /** {@code view} boşsa talebin süresi dolmuştur (EXPIRED olarak kaydedildi). */
    private record Decision(ApprovalView view) {

        static Decision of(ApprovalView view) {
            return new Decision(view);
        }

        static Decision expired() {
            return new Decision(null);
        }
    }
}
