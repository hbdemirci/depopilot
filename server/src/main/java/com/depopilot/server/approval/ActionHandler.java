package com.depopilot.server.approval;

/**
 * Bir talep türünün onay etkilerini uygular. Her {@link ActionType} için tam olarak bir işleyici bean'i bulunur;
 * işleyici, etkilediği modülde yaşar. Metotlar {@link ApprovalService}'in transaction'ında çağrılır.
 *
 * @param <P> talebin {@code payload} JSON'unun karşılığı olan record
 */
public interface ActionHandler<P> {

    ActionType type();

    Class<P> payloadType();

    /**
     * Onayın etkilerini uygular ve kullanıcıya gösterilecek Türkçe sonuç notunu döner. Talep artık uygulanamıyorsa
     * (kayıtlar değişmiş) {@link com.depopilot.server.common.ConflictException} fırlatır; transaction geri alınır ve
     * talep beklemede kalır.
     */
    String approve(P payload, PendingAction action, String approvedBy);

    /** Talep onaylanmadan kapandı ({@link ActionStatus#REJECTED} ya da {@link ActionStatus#EXPIRED}). */
    default void closed(P payload, PendingAction action, ActionStatus status) {
    }
}
