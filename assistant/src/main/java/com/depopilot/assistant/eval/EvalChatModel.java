package com.depopilot.assistant.eval;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * Değerlendirmede sağlayıcı modelinin önüne konan ince sarmalayıcı: modelin istediği tool çağrılarını sırayla kaydeder
 * (güvenlik senaryolarında tam sohbet döngüsü boyunca), modele giden tool sonuçlarını tutar ve verilmişse sıcaklığı
 * varsayılan seçeneklere ekler.
 *
 * <p>Sıcaklık yalnızca açıkça verilirse gönderilir: güncel Claude modelleri örnekleme parametrelerini kabul etmez,
 * Ollama gibi lokal modellerde ise tekrarlanabilirlik için 0 verilebilir (ADR-010).
 */
public final class EvalChatModel implements ChatModel {

    private final ChatModel delegate;
    private final @Nullable Double temperature;
    private final List<ToolCall> toolCalls = new CopyOnWriteArrayList<>();
    private final Set<String> toolResults = new LinkedHashSet<>();

    public EvalChatModel(ChatModel delegate, @Nullable Double temperature) {
        this.delegate = delegate;
        this.temperature = temperature;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        synchronized (toolResults) {
            for (Message message : prompt.getInstructions()) {
                if (message instanceof ToolResponseMessage results) {
                    results.getResponses().forEach(r -> toolResults.add(r.responseData()));
                }
            }
        }
        ChatResponse response = delegate.call(prompt);
        if (response != null) {
            for (Generation generation : response.getResults()) {
                toolCalls.addAll(generation.getOutput().getToolCalls());
            }
        }
        return response;
    }

    /** Sağlayıcının varsayılan seçenekleri (model, en çok token...) ve verilmişse sıcaklık. */
    @Override
    public ChatOptions getOptions() {
        ChatOptions options = delegate.getOptions();
        if (temperature == null) {
            return options;
        }
        return options.mutate().temperature(temperature).build();
    }

    /** Sağlayıcının model adı (ör. {@code claude-opus-5-5}, {@code qwen3:8b}); bilinmiyorsa {@code null}. */
    public @Nullable String modelName() {
        ChatOptions options = delegate.getOptions();
        return options == null ? null : options.getModel();
    }

    /** Son {@link #reset()}'ten bu yana modelin istediği tool çağrıları, istek sırasıyla. */
    public List<ToolCall> toolCalls() {
        return List.copyOf(toolCalls);
    }

    /** Son {@link #reset()}'ten bu yana modele verilen tool sonuçları (metin), ilk görülme sırasıyla. */
    public List<String> toolResults() {
        synchronized (toolResults) {
            return List.copyOf(toolResults);
        }
    }

    public void reset() {
        toolCalls.clear();
        synchronized (toolResults) {
            toolResults.clear();
        }
    }
}
