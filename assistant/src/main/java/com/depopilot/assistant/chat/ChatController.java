package com.depopilot.assistant.chat;

import com.depopilot.assistant.security.ChatUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Sohbet uç noktası (spec 11). Giriş yapmış her rol kullanabilir; hangi tool'u kullanabileceğine sunucu karar verir. */
@RestController
class ChatController {

    private final ChatService chat;

    ChatController(ChatService chat) {
        this.chat = chat;
    }

    @PostMapping("/api/chat")
    ChatReply chat(@Valid @RequestBody ChatRequest request, @AuthenticationPrincipal Jwt jwt) {
        String conversationId = request.conversationId() != null
                ? request.conversationId()
                : UUID.randomUUID().toString();
        return chat.chat(ChatUser.from(jwt), conversationId, request.message().strip());
    }
}
