package com.depopilot.assistant.chat;

import com.depopilot.assistant.mcp.Attachment;
import java.util.List;

/**
 * {@code POST /api/chat} yanıtı (spec 11).
 *
 * @param conversationId istekte verilen ya da yeni üretilen konuşma kimliği; sonraki mesajlarda geri gönderilir
 * @param reply modelin Türkçe yanıtı
 * @param attachments bu istekte çağrılan tool'ların sonuçlarındaki kayıt referansları (plan, onay talebi, sipariş…)
 */
public record ChatReply(String conversationId, String reply, List<Attachment> attachments) {

    public ChatReply {
        attachments = List.copyOf(attachments);
    }
}
