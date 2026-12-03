package com.depopilot.assistant.chat;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Sohbet belleği ve tool döngüsü sınırları.
 *
 * @param memoryMaxMessages konuşma başına tutulan son mesaj sayısı (spec 11); bellek soru-yanıt çiftleri halinde
 *     yazıldığı için çift sayıdır, böylece pencere hiçbir zaman bir yanıtla başlamaz
 * @param maxConversations bellekte tutulan en fazla konuşma; aşılırsa en uzun süredir kullanılmayan unutulur
 * @param maxCallsPerTool tek bir istekte aynı tool'un en fazla çağrılma sayısı
 * @param maxToolCalls tek bir istekte toplam tool çağrısı sınırı; aşılırsa istek durdurulur (kaçak döngü ve maliyet)
 */
@Validated
@ConfigurationProperties("depopilot.assistant.chat")
public record ChatProperties(
        @Positive int memoryMaxMessages,
        @Positive int maxConversations,
        @Positive int maxCallsPerTool,
        @Positive int maxToolCalls) {

    public ChatProperties {
        if (memoryMaxMessages % 2 != 0) {
            throw new IllegalArgumentException("depopilot.assistant.chat.memory-max-messages çift sayı olmalı");
        }
    }
}
