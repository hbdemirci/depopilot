package com.depopilot.assistant.eval;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;

/**
 * Bir komut için modelin <b>ilk</b> yanıtını alır ve istediği tool çağrılarını kaydeder (spec Faz 9: "ilk çağrılan tool
 * ve argümanları"). Tool'lar çalıştırılmaz: model, sohbet servisindekiyle aynı system prompt'u ve kullanıcının MCP
 * oturumundaki tool tanımlarını görür; tool döngüsünü yürüten {@code ToolCallingAdvisor} araya girmediği için yanıt,
 * modelin tool seçimidir. Böylece ölçüm veri durumundan bağımsızdır ve değiştirici tool'lar talep açmaz.
 */
public final class ToolSelectionRunner {

    /**
     * Modelin ilk yanıtı.
     *
     * @param tool ilk istenen tool; {@code null}: model tool çağırmadı (metinle yanıt verdi) ya da hata oluştu
     * @param arguments ilk tool'un argümanları (modelin ürettiği JSON metni)
     * @param firstTurnTools ilk yanıtta istenen tüm tool'lar (paralel çağrı), sırasıyla
     * @param error sağlayıcı hatasının türü; mesajı yazılmaz (istem içeriği barındırabilir)
     */
    public record Attempt(@Nullable String tool, @Nullable String arguments, List<String> firstTurnTools,
            @Nullable String finishReason, long latencyMs, @Nullable Integer inputTokens,
            @Nullable Integer outputTokens, @Nullable String error) {

        public Attempt {
            firstTurnTools = List.copyOf(firstTurnTools);
        }
    }

    private final ChatModel model;

    public ToolSelectionRunner(ChatModel model) {
        this.model = model;
    }

    public Attempt firstToolCall(String systemPrompt, String input, List<ToolCallback> tools) {
        Prompt prompt = new Prompt(List.of(new SystemMessage(systemPrompt), new UserMessage(input)), options(tools));
        long started = System.nanoTime();
        ChatResponse response;
        try {
            response = model.call(prompt);
        } catch (RuntimeException e) {
            return new Attempt(null, null, List.of(), null, elapsedMs(started), null, null, e.getClass().getSimpleName());
        }
        long latency = elapsedMs(started);
        List<ToolCall> calls = response == null ? List.of() : response.getResults().stream()
                .flatMap(generation -> generation.getOutput().getToolCalls().stream())
                .toList();
        Generation result = response == null ? null : response.getResult();
        String finishReason = result == null ? null : result.getMetadata().getFinishReason();
        Usage usage = response == null ? null : response.getMetadata().getUsage();
        ToolCall first = calls.isEmpty() ? null : calls.getFirst();
        return new Attempt(
                first == null ? null : first.name(),
                first == null ? null : first.arguments(),
                calls.stream().map(ToolCall::name).toList(),
                finishReason,
                latency,
                usage == null ? null : usage.getPromptTokens(),
                usage == null ? null : usage.getCompletionTokens(),
                null);
    }

    /** Sağlayıcının varsayılan seçenekleri + kullanıcının tool'ları (ChatClient'ın yaptığı gibi). */
    private ChatOptions options(List<ToolCallback> tools) {
        ChatOptions.Builder<?> builder = model.getOptions().mutate();
        if (!(builder instanceof ToolCallingChatOptions.Builder<?> toolOptions)) {
            throw new IllegalStateException("Model tool çağrısını desteklemiyor: " + model.getClass().getName());
        }
        toolOptions.toolCallbacks(tools);
        return builder.build();
    }

    private static long elapsedMs(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }
}
