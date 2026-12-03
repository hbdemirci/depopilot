package com.depopilot.assistant.chat;

import com.depopilot.assistant.mcp.AttachmentCollectingToolCallback;
import com.depopilot.assistant.mcp.AttachmentCollector;
import com.depopilot.assistant.mcp.McpAuthorizationException;
import com.depopilot.assistant.mcp.McpConnectionException;
import com.depopilot.assistant.mcp.McpSession;
import com.depopilot.assistant.mcp.UserMcpSessions;
import com.depopilot.assistant.security.ChatUser;
import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.model.tool.DefaultToolCallingManager;
import org.springframework.ai.model.tool.ToolCallLimitBehavior;
import org.springframework.ai.model.tool.ToolCallLimitExceededException;
import org.springframework.ai.tool.ToolCallback;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bir sohbet mesajını yanıtlar (spec 11): kullanıcının kendi MCP oturumundaki tool'larla modeli çağırır, tool
 * sonuçlarındaki {@code refs} kayıtlarını yanıtın eklerine toplar ve konuşmanın son N mesajını hatırlar.
 *
 * <p>Tool döngüsünü Spring AI'ın {@link ToolCallingAdvisor}'ü isteği yapan thread'de yürütür; tool çağrıları
 * kullanıcının MCP istemcisinden, yani kendi token'ıyla gider (ADR-008).
 *
 * <p>Bellek tool döngüsünün dışında tutulur: yalnızca kullanıcının mesajı ve modelin son yanıtı yazılır. Böylece
 * pencere bir tool çağrısını sonucundan ayıramaz, modelin düşünme blokları ve eski tool sonuçları (güvenilmeyen müşteri
 * notları dahil) sonraki isteklere taşınmaz, güncel veri için tool yeniden çağrılır. Başarısız istek belleğe yazılmaz.
 */
public class ChatService {

    static final String EMPTY_REPLY = "Bu isteğe yanıt üretilemedi. Lütfen sorunuzu farklı biçimde tekrar sorun.";
    static final String REFUSAL_REPLY = "Bu isteğe yardımcı olamıyorum.";

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final @Nullable ChatClient chatClient;
    private final UserMcpSessions sessions;
    private final ChatMemory memory;
    private final JsonMapper json;

    /**
     * @param chatClient {@code null} ise hiçbir LLM sağlayıcısı açılmamıştır; her istek
     *     {@link ChatFailureException.Reason#NOT_CONFIGURED} ile reddedilir
     */
    public ChatService(@Nullable ChatClient chatClient, UserMcpSessions sessions, ChatMemory memory, JsonMapper json) {
        this.chatClient = chatClient;
        this.sessions = sessions;
        this.memory = memory;
        this.json = json;
    }

    /**
     * Tool döngüsü sınırları uygulanmış istemci. Tool'lar yalnızca isteğe verilen callback'lerden çözülür (Spring AI
     * varsayılanı); model, kullanıcının oturumunda olmayan bir tool'u çağıramaz.
     */
    public static ChatClient chatClient(ChatModel model, ChatProperties properties, ObservationRegistry observations) {
        DefaultToolCallingManager toolCalling = DefaultToolCallingManager.builder()
                .observationRegistry(observations)
                .maxCallsPerTool(properties.maxCallsPerTool())
                .maxTotalToolCalls(properties.maxToolCalls())
                .onLimitExceeded(ToolCallLimitBehavior.THROW)
                .build();
        return ChatClient.builder(model, observations, null, null,
                        ToolCallingAdvisor.builder().toolCallingManager(toolCalling))
                .build();
    }

    /**
     * @throws ChatFailureException model yapılandırılmamış, yanıt vermedi veya tool sınırı aşıldı
     * @throws McpConnectionException sunucuya ulaşılamadı
     * @throws McpAuthorizationException sunucu kullanıcının token'ını reddetti
     */
    public ChatReply chat(ChatUser user, String conversationId, String message) {
        if (chatClient == null) {
            throw new ChatFailureException(ChatFailureException.Reason.NOT_CONFIGURED);
        }
        McpSession session = sessions.sessionFor(user);
        AttachmentCollector attachments = new AttachmentCollector(json);
        List<ToolCallback> tools = session.tools().stream()
                .map(tool -> (ToolCallback) new AttachmentCollectingToolCallback(tool, attachments))
                .toList();
        // Konuşmalar kullanıcıya bağlıdır: başka bir kullanıcı aynı conversationId ile bu belleği okuyamaz.
        String memoryKey = user.username() + ":" + conversationId;
        List<Message> history = memory.get(memoryKey);

        ChatResponse response;
        try {
            response = chatClient.prompt()
                    .system(SystemPrompt.forUser(user.role(), session.serverInstructions()))
                    .messages(history)
                    .user(message)
                    .toolCallbacks(tools)
                    .call()
                    .chatResponse();
        } catch (McpConnectionException | McpAuthorizationException e) {
            sessions.invalidate(user);
            throw e;
        } catch (ToolCallLimitExceededException e) {
            // ToolCallingAdvisor bunu yanıta çevirir (bkz. replyText); başka bir yürütücü atarsa da aynı sonuç.
            log.warn("Tool çağrısı sınırı aşıldı");
            throw new ChatFailureException(ChatFailureException.Reason.TOO_MANY_STEPS, e);
        } catch (RuntimeException e) {
            // Sağlayıcı hata mesajı istem içeriği barındırabilir; yalnızca türü loglanır.
            log.warn("Dil modeli çağrısı başarısız: {}", e.getClass().getName());
            throw new ChatFailureException(ChatFailureException.Reason.MODEL_FAILED, e);
        }

        String reply = replyText(response);
        synchronized (memory) {
            memory.add(memoryKey, List.of(new UserMessage(message), new AssistantMessage(reply)));
        }
        return new ChatReply(conversationId, reply, attachments.attachments());
    }

    /**
     * Modelin son metni. Reddetme (Anthropic {@code refusal}, OpenAI {@code content_filter}) ve boş yanıt sabit bir
     * Türkçe metne çevrilir; düşünme blokları yanıta girmez (Anthropic'te ilk sonuç cevabın kendisidir).
     *
     * @throws ChatFailureException tool döngüsü sınırı aşıldı ({@link ToolCallingAdvisor} istisnayı yakalayıp İngilizce
     *     bir mesajla yanıt olarak döndürür; kullanıcıya o metin değil Türkçe hata gider)
     */
    static String replyText(@Nullable ChatResponse response) {
        Generation result = response == null ? null : response.getResult();
        if (result == null) {
            return EMPTY_REPLY;
        }
        String finishReason = result.getMetadata().getFinishReason();
        if (ToolCallLimitExceededException.FINISH_REASON.equals(finishReason)) {
            log.warn("Tool çağrısı sınırı aşıldı");
            throw new ChatFailureException(ChatFailureException.Reason.TOO_MANY_STEPS);
        }
        if ("refusal".equalsIgnoreCase(finishReason) || "content_filter".equalsIgnoreCase(finishReason)) {
            return REFUSAL_REPLY;
        }
        String text = result.getOutput().getText();
        return text == null || text.isBlank() ? EMPTY_REPLY : text.strip();
    }
}
