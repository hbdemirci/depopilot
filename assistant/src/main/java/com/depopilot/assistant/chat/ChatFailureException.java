package com.depopilot.assistant.chat;

/** Sohbet isteği modelden yanıt alınamadan bitti. Mesajlar kullanıcıya gösterilir (Türkçe). */
public final class ChatFailureException extends RuntimeException {

    public enum Reason {
        /** Hiçbir LLM sağlayıcısı profili açılmadı (503). */
        NOT_CONFIGURED("Sohbet asistanı şu anda kullanılamıyor: dil modeli yapılandırılmamış."),
        /** Dil modeli çağrısı başarısız oldu (502). */
        MODEL_FAILED("Dil modeline şu anda ulaşılamıyor. Lütfen biraz sonra tekrar deneyin."),
        /** Tool döngüsü sınırı aşıldı (422). */
        TOO_MANY_STEPS("Bu istek çok fazla adım gerektirdi. Lütfen soruyu daraltıp tekrar deneyin.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }
    }

    private final Reason reason;

    public ChatFailureException(Reason reason, Throwable cause) {
        super(reason.message, cause);
        this.reason = reason;
    }

    public ChatFailureException(Reason reason) {
        super(reason.message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
