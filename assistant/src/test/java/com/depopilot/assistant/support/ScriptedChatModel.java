package com.depopilot.assistant.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

/**
 * Testlerde LLM yerine geçen deterministik model: her çağrıda bir {@link Script} prompt'a bakıp bir sonraki asistan
 * mesajını (tool çağrısı ya da metin) üretir. Gelen prompt'lar kaydedilir; testler modele ne gönderildiğini (system
 * prompt, bellek, tool sonuçları, tool listesi) doğrular. Script durumsuz olduğu için eşzamanlı isteklerde güvenlidir.
 */
public final class ScriptedChatModel implements ChatModel {

    @FunctionalInterface
    public interface Script {
        AssistantMessage next(Prompt prompt);
    }

    private volatile Script script;
    private final List<Prompt> prompts = new CopyOnWriteArrayList<>();

    public ScriptedChatModel(Script script) {
        this.script = script;
    }

    /** Paylaşılan test bağlamında her test kendi betiğini kurar. */
    public void setScript(Script script) {
        this.script = script;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        return new ChatResponse(List.of(new Generation(script.next(prompt))));
    }

    /** ChatClient varsayılan seçenekleri {@code mutate()} ile kopyalar; tool callback'leri bu seçeneklere eklenir. */
    @Override
    public ChatOptions getOptions() {
        return ToolCallingChatOptions.builder().build();
    }

    public List<Prompt> prompts() {
        return List.copyOf(prompts);
    }

    public void reset() {
        prompts.clear();
    }

    /**
     * Kullanıcı mesajına {@code tool}'u {@code argumentsJson} ile çağırarak, tool sonucuna ise sonucu aynen aktaran bir
     * metinle ({@code "Sonuç: ..."}) yanıt veren betik.
     */
    public static Script callToolThenReport(String tool, String argumentsJson) {
        return prompt -> {
            ToolResponseMessage response = lastToolResponse(prompt);
            if (response == null) {
                return toolCall(tool, argumentsJson);
            }
            return text("Sonuç: " + response.getResponses().getFirst().responseData());
        };
    }

    /** Her mesaja aynı metinle yanıt veren betik. */
    public static Script reply(String text) {
        return prompt -> text(text);
    }

    public static AssistantMessage text(String text) {
        return new AssistantMessage(text);
    }

    public static AssistantMessage toolCall(String tool, String argumentsJson) {
        return AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall("call-" + tool, "function", tool, argumentsJson)))
                .build();
    }

    /** Prompt'un son mesajı bir tool sonucuysa o; değilse {@code null} (yeni kullanıcı mesajı). */
    public static @Nullable ToolResponseMessage lastToolResponse(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        Message last = messages.getLast();
        return last instanceof ToolResponseMessage response ? response : null;
    }

    /** Prompt'taki son kullanıcı mesajının metni. */
    public static String lastUserText(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i) instanceof UserMessage user) {
                return user.getText();
            }
        }
        throw new IllegalStateException("Prompt'ta kullanıcı mesajı yok");
    }

    /** Modele bu prompt'ta sunulan tool adları. */
    public static List<String> toolNames(Prompt prompt) {
        if (!(prompt.getOptions() instanceof ToolCallingChatOptions options)) {
            return List.of();
        }
        return options.getToolCallbacks().stream().map(t -> t.getToolDefinition().name()).toList();
    }
}
