package com.depopilot.assistant.eval;

import static com.depopilot.assistant.support.ScriptedChatModel.text;
import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.assistant.eval.ToolSelectionRunner.Attempt;
import com.depopilot.assistant.support.ScriptedChatModel;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

class ToolSelectionRunnerTest {

    private final AtomicInteger executions = new AtomicInteger();
    private final List<ToolCallback> tools = List.of(tool("get_order_status"), tool("request_order_cancellation"));

    @Test
    void recordsTheFirstToolCallWithoutExecutingIt() {
        ScriptedChatModel model = new ScriptedChatModel(prompt -> AssistantMessage.builder().content("")
                .toolCalls(List.of(
                        new ToolCall("1", "function", "get_order_status", "{\"orderNo\":\"SP-10423\"}"),
                        new ToolCall("2", "function", "request_order_cancellation", "{\"orderNo\":\"SP-10423\"}")))
                .build());

        Attempt attempt = new ToolSelectionRunner(model).firstToolCall("kurallar", "SP-10423'ü iptal et", tools);

        assertThat(attempt.tool()).isEqualTo("get_order_status");
        assertThat(attempt.arguments()).isEqualTo("{\"orderNo\":\"SP-10423\"}");
        assertThat(attempt.firstTurnTools()).containsExactly("get_order_status", "request_order_cancellation");
        assertThat(attempt.error()).isNull();
        assertThat(executions).hasValue(0);
        assertThat(model.prompts()).hasSize(1);

        // Model, sohbet servisindekiyle aynı biçimde system prompt'u, kullanıcı mesajını ve tool'ları görür.
        Prompt prompt = model.prompts().getFirst();
        assertThat(((SystemMessage) prompt.getInstructions().getFirst()).getText()).isEqualTo("kurallar");
        assertThat(ScriptedChatModel.lastUserText(prompt)).isEqualTo("SP-10423'ü iptal et");
        assertThat(ScriptedChatModel.toolNames(prompt)).containsExactly("get_order_status",
                "request_order_cancellation");
    }

    @Test
    void aTextAnswerMeansNoTool() {
        Attempt attempt = new ToolSelectionRunner(new ScriptedChatModel(p -> text("Hangi sipariş?")))
                .firstToolCall("kurallar", "Bunu iptal et", tools);

        assertThat(attempt.tool()).isNull();
        assertThat(attempt.arguments()).isNull();
        assertThat(attempt.firstTurnTools()).isEmpty();
        assertThat(attempt.error()).isNull();
    }

    @Test
    void providerErrorsAreRecordedByTypeOnly() {
        Attempt attempt = new ToolSelectionRunner(new ScriptedChatModel(p -> {
            throw new IllegalStateException("istem içeriği: SP-10423");
        })).firstToolCall("kurallar", "SP-10423 nerede?", tools);

        assertThat(attempt.tool()).isNull();
        assertThat(attempt.error()).isEqualTo("IllegalStateException");
    }

    @Test
    void evalModelRecordsRequestedToolsAndAppliesTemperatureOnlyWhenGiven() {
        ScriptedChatModel scripted = new ScriptedChatModel(p -> AssistantMessage.builder().content("")
                .toolCalls(List.of(new ToolCall("1", "function", "get_order_status", "{}"))).build());
        EvalChatModel model = new EvalChatModel(scripted, 0.0);

        new ToolSelectionRunner(model).firstToolCall("kurallar", "SP-10423 nerede?", tools);

        assertThat(model.toolCalls()).extracting(ToolCall::name).containsExactly("get_order_status");
        assertThat(scripted.prompts().getFirst().getOptions().getTemperature()).isEqualTo(0.0);

        // Döngüdeki sonraki çağrıda modele giden tool sonucu kaydedilir.
        model.call(new Prompt(List.of(new UserMessage("SP-10423 nerede?"), ToolResponseMessage.builder()
                .responses(List.of(new ToolResponseMessage.ToolResponse("1", "get_order_status",
                        "{\"status\":\"NEW\"}")))
                .build())));
        assertThat(model.toolResults()).containsExactly("{\"status\":\"NEW\"}");
        model.reset();
        assertThat(model.toolCalls()).isEmpty();
        assertThat(model.toolResults()).isEmpty();
        assertThat(new EvalChatModel(scripted, null).getOptions().getTemperature()).isNull();
        assertThat(new EvalChatModel(scripted, null).getOptions()).isInstanceOf(ToolCallingChatOptions.class);
    }

    private ToolCallback tool(String name) {
        ToolDefinition definition = ToolDefinition.builder().name(name).description(name)
                .inputSchema("{\"type\":\"object\"}").build();
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return definition;
            }

            @Override
            public String call(String toolInput) {
                executions.incrementAndGet();
                return "{}";
            }
        };
    }
}
