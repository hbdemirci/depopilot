package com.depopilot.assistant.demo;

import java.util.List;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

/** {@link DemoScript}'i çalıştıran durumsuz model (prompt kaydetmez; uzun süre açık kalabilir). */
public final class DemoChatModel implements ChatModel {

    public static final String MODEL_NAME = "demo-kural";

    private final DemoScript script = new DemoScript();

    @Override
    public ChatResponse call(Prompt prompt) {
        return new ChatResponse(List.of(new Generation(script.next(prompt))));
    }

    /** Model adı değerlendirme sonuçlarında görünür (ADR-010): bu bir dil modeli değil, anahtar kelime kurallarıdır. */
    @Override
    public ChatOptions getOptions() {
        return ToolCallingChatOptions.builder().model(MODEL_NAME).build();
    }
}
