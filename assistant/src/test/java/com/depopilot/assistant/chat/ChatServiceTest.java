package com.depopilot.assistant.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depopilot.assistant.security.UserRole;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

/** Modelin yanıtından kullanıcıya dönen metin ve system prompt. */
class ChatServiceTest {

    @Test
    void finalAnswerIsTheFirstGenerationAndThinkingIsIgnored() {
        ChatResponse response = new ChatResponse(List.of(
                new Generation(new AssistantMessage("  Yarın için 2 araçlık plan onayınızı bekliyor.  ")),
                new Generation(new AssistantMessage("düşünme bloğu"))));

        assertThat(ChatService.replyText(response)).isEqualTo("Yarın için 2 araçlık plan onayınızı bekliyor.");
    }

    @Test
    void refusalAndEmptyAnswersBecomeFixedTurkishReplies() {
        assertThat(ChatService.replyText(response("Hayır.", "refusal"))).isEqualTo(ChatService.REFUSAL_REPLY);
        assertThat(ChatService.replyText(response("x", "content_filter"))).isEqualTo(ChatService.REFUSAL_REPLY);
        assertThat(ChatService.replyText(response("  ", "end_turn"))).isEqualTo(ChatService.EMPTY_REPLY);
        assertThat(ChatService.replyText(new ChatResponse(List.of()))).isEqualTo(ChatService.EMPTY_REPLY);
        assertThat(ChatService.replyText(null)).isEqualTo(ChatService.EMPTY_REPLY);
    }

    @Test
    void systemPromptContainsRulesRoleAndServerInstructions() {
        String prompt = SystemPrompt.forUser(UserRole.PICKER, "Sunucu talimatı {x}");

        assertThat(prompt).startsWith(SystemPrompt.RULES)
                .contains("Konuştuğun kullanıcının rolü: Toplayıcı.", "Sunucu talimatı {x}")
                .contains("propose_shipment_plan", "untrustedCustomerNote", "onayınızı bekliyor");
        assertThat(SystemPrompt.forUser(UserRole.CUSTOMER, null)).doesNotContain("sunucusunun talimatları");
    }

    @Test
    void memoryWindowMustHoldWholeQuestionAnswerPairs() {
        assertThatThrownBy(() -> new ChatProperties(19, 10, 8, 20)).isInstanceOf(IllegalArgumentException.class);
    }

    private static ChatResponse response(String text, String finishReason) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text),
                ChatGenerationMetadata.builder().finishReason(finishReason).build())));
    }
}
