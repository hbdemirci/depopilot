package com.depopilot.assistant.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * {@code POST /api/chat} gövdesi (spec 11).
 *
 * @param conversationId boşsa yeni konuşma başlar ve yanıtta yeni kimlik döner
 * @param message kullanıcının mesajı
 */
public record ChatRequest(
        @Nullable
        @Pattern(regexp = "[A-Za-z0-9_-]{1,64}",
                message = "conversationId en fazla 64 karakter olmalı ve yalnızca harf, rakam, '-' ve '_' içermeli.")
        String conversationId,
        @NotBlank(message = "Mesaj boş olamaz.")
        @Size(max = ChatRequest.MAX_MESSAGE_LENGTH, message = "Mesaj en fazla 2000 karakter olabilir.")
        String message) {

    public static final int MAX_MESSAGE_LENGTH = 2000;
}
