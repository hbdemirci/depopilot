package com.depopilot.assistant.chat;

import com.depopilot.assistant.mcp.UserMcpSessions;
import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sohbet bileşenleri. LLM sağlayıcısını Spring AI'ın auto-config'i profile göre kurar ({@code anthropic},
 * {@code openai}, {@code ollama}); profil yoksa {@link ChatModel} olmaz ve uygulama yine açılır, sohbet 503 döner.
 */
@Configuration(proxyBeanMethods = false)
class ChatConfig {

    private static final Logger log = LoggerFactory.getLogger(ChatConfig.class);

    @Bean
    ChatMemoryRepository chatMemoryRepository(ChatProperties properties) {
        return new BoundedChatMemoryRepository(properties.maxConversations());
    }

    @Bean
    ChatMemory chatMemory(ChatMemoryRepository repository, ChatProperties properties) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(properties.memoryMaxMessages())
                .build();
    }

    @Bean
    ChatService chatService(ObjectProvider<ChatModel> chatModels, UserMcpSessions sessions, ChatMemory memory,
            ChatProperties properties, JsonMapper json, ObjectProvider<ObservationRegistry> observations) {
        List<ChatModel> models = chatModels.orderedStream().toList();
        if (models.size() > 1) {
            throw new IllegalStateException(
                    "Birden fazla LLM sağlayıcısı etkin; anthropic, openai ve ollama profillerinden yalnızca birini açın.");
        }
        if (models.isEmpty()) {
            log.warn("LLM sağlayıcısı profili açılmadı (anthropic | openai | ollama); /api/chat 503 dönecek.");
            return new ChatService(null, sessions, memory, json);
        }
        ObservationRegistry registry = observations.getIfUnique(() -> ObservationRegistry.NOOP);
        return new ChatService(ChatService.chatClient(models.getFirst(), properties, registry), sessions, memory,
                json);
    }
}
