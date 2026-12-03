package com.depopilot.assistant.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.assistant.AssistantApplication;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Her LLM profili tam olarak bir {@link ChatModel} açar ve application.yml'deki model ayarları uygulanır. Sağlayıcıya
 * istek gönderilmez (anahtar yoksa sahtesi verilir).
 */
class ProviderProfilesTest {

    @ParameterizedTest
    @CsvSource({
            "anthropic, AnthropicChatModel, ANTHROPIC_MODEL, claude-opus-5-5, 16000",
            "openai, OpenAiChatModel, OPENAI_MODEL, gpt-5-mini, ",
            "ollama, OllamaChatModel, OLLAMA_MODEL, qwen3:8b, "})
    void profileEnablesExactlyOneConfiguredChatModel(String profile, String modelClass, String modelVariable,
            String defaultModel, Integer maxTokens) {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(AssistantApplication.class)
                .profiles(profile)
                .properties(Map.of(
                        "server.port", "0",
                        "ANTHROPIC_API_KEY", "test-anthropic-key",
                        "OPENAI_API_KEY", "test-openai-key"))
                .run()) {
            // Yerel .env model adını değiştirmiş olabilir; yoksa application.yml varsayılanı geçerlidir.
            String model = context.getEnvironment().getProperty(modelVariable, defaultModel);
            Map<String, ChatModel> models = context.getBeansOfType(ChatModel.class);

            assertThat(models).hasSize(1);
            ChatModel chatModel = models.values().iterator().next();
            assertThat(chatModel.getClass().getSimpleName()).isEqualTo(modelClass);
            ChatOptions options = chatModel.getOptions();
            assertThat(options.getModel()).isEqualTo(model);
            if (maxTokens != null) {
                assertThat(options.getMaxTokens()).isEqualTo(maxTokens);
            }
            assertThat(context.getBean(ChatService.class)).isNotNull();
        }
    }
}
