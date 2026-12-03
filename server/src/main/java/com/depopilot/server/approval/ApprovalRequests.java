package com.depopilot.server.approval;

import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.TextSearch;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Onay talebi oluşturma ve talep sorgulama. Aksiyon tool'larının servisleri talebi bununla, kendi transaction'ları
 * içinde açar (ör. plan kaydıyla aynı transaction'da). Kararlar {@link ApprovalService}'tedir; bu ayrım işleyicilerin
 * (talep de açan servisler) karar servisine bağımlı olmasını, dolayısıyla döngüsel bağımlılığı önler.
 */
@Component
public class ApprovalRequests {

    /** Talep gerekçesinin en fazla uzunluğu. */
    public static final int MAX_REASON_LENGTH = 300;

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final PendingActionRepository actions;
    private final JsonMapper json;
    private final ApprovalProperties properties;
    private final Clock clock;

    public ApprovalRequests(PendingActionRepository actions, JsonMapper json, ApprovalProperties properties,
            Clock clock) {
        this.actions = actions;
        this.json = json;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Yeni bir PENDING talep kaydeder.
     *
     * @param payload talebin parametreleri (record); JSON olarak saklanır
     * @param summary sunucunun ürettiği Türkçe özet; serbest metin (gerekçe) içermemeli
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public PendingAction create(ActionType type, Object payload, String summary, Requester requester) {
        Map<String, Object> map = json.convertValue(payload, MAP);
        return actions.save(new PendingAction(type, map, summary, requester, LocalDateTime.now(clock),
                properties.ttl()));
    }

    /** Payload alanına göre bekleyen talep (ör. aynı sipariş için açık iptal talebi). */
    @Transactional(readOnly = true)
    public Optional<PendingAction> findPending(ActionType type, String payloadKey, Object value) {
        return findLatest(type, payloadKey, value).filter(a -> a.getStatus() == ActionStatus.PENDING);
    }

    /** Payload alanına göre en yeni talep, durumundan bağımsız. */
    @Transactional(readOnly = true)
    public Optional<PendingAction> findLatest(ActionType type, String payloadKey, Object value) {
        return actions.findLatestByPayload(type.name(), payloadKey, String.valueOf(value));
    }

    /** Talep gerekçesi: zorunlu, en fazla {@value #MAX_REASON_LENGTH} karakter; kırpılmış döner. */
    public static String requireReason(String reason) {
        if (!TextSearch.hasText(reason)) {
            throw new InvalidInputException("Gerekçe (reason) boş olamaz.");
        }
        String trimmed = reason.trim();
        if (trimmed.length() > MAX_REASON_LENGTH) {
            throw new InvalidInputException("Gerekçe en fazla %d karakter olabilir.".formatted(MAX_REASON_LENGTH));
        }
        return trimmed;
    }

    <P> P payload(PendingAction action, Class<P> type) {
        return json.convertValue(action.getPayload(), type);
    }
}
