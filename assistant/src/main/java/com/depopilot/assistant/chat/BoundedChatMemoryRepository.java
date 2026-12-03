package com.depopilot.assistant.chat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;

/**
 * Bellekte, en fazla {@code maxConversations} konuşma tutan depo; dolunca en uzun süredir kullanılmayan konuşma
 * unutulur. Spring AI'ın {@code InMemoryChatMemoryRepository}'si sınırsız büyüdüğü için kullanılmaz. Asistanın
 * veritabanı yoktur; yeniden başlatınca konuşmalar silinir (spec 11 yalnızca "son N mesaj" ister).
 */
public final class BoundedChatMemoryRepository implements ChatMemoryRepository {

    private final Map<String, List<Message>> conversations;

    public BoundedChatMemoryRepository(int maxConversations) {
        this.conversations = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, List<Message>> eldest) {
                return size() > maxConversations;
            }
        };
    }

    @Override
    public synchronized List<String> findConversationIds() {
        return new ArrayList<>(conversations.keySet());
    }

    @Override
    public synchronized List<Message> findByConversationId(String conversationId) {
        List<Message> messages = conversations.get(conversationId);
        return messages == null ? List.of() : messages;
    }

    @Override
    public synchronized void saveAll(String conversationId, List<Message> messages) {
        conversations.put(conversationId, List.copyOf(messages));
    }

    @Override
    public synchronized void deleteByConversationId(String conversationId) {
        conversations.remove(conversationId);
    }
}
