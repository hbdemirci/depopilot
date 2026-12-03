package com.depopilot.assistant.chat;

import static com.depopilot.assistant.support.FakeMcpServer.failingTool;
import static com.depopilot.assistant.support.FakeMcpServer.tool;
import static com.depopilot.assistant.support.TestUsers.bearer;
import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.assistant.mcp.McpAuthorizationException;
import com.depopilot.assistant.security.UserRole;
import com.depopilot.assistant.support.FakeMcpServer;
import com.depopilot.assistant.support.ScriptedChatModel;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * {@code POST /api/chat}: betikli model + gerçek MCP istemcisi + sahte MCP sunucusu. Tool çağrılarının kullanıcının
 * token'ıyla gittiği, eklerin toplandığı, belleğin kullanıcıya bağlı olduğu ve hataların Türkçe ProblemDetail
 * döndüğü doğrulanır.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ChatControllerTest.ModelConfig.class)
class ChatControllerTest {

    private static final String PLAN_RESULT = """
            {"planId":41,"status":"PENDING_APPROVAL","refs":[{"type":"SHIPMENT_PLAN","id":41},\
            {"type":"PENDING_ACTION","id":7}]}""";

    private static final FakeMcpServer MCP = FakeMcpServer.start(
            tool("propose_shipment_plan", args -> PLAN_RESULT),
            tool("list_orders", args -> "{\"items\":[],\"refs\":[{\"type\":\"ORDER\",\"id\":5,\"key\":\"SP-10423\"}]}"),
            failingTool("approve_plan", "Bu işlem için yetkiniz yok."));

    @TestConfiguration(proxyBeanMethods = false)
    static class ModelConfig {

        @Bean
        ScriptedChatModel scriptedChatModel() {
            return new ScriptedChatModel(ScriptedChatModel.reply("Merhaba."));
        }
    }

    @DynamicPropertySource
    static void mcpServer(DynamicPropertyRegistry registry) {
        registry.add("depopilot.assistant.mcp.server-url", MCP::url);
    }

    @AfterAll
    static void stopServer() {
        MCP.close();
    }

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ScriptedChatModel model;

    @BeforeEach
    void reset() {
        MCP.reset();
        model.reset();
    }

    @Test
    void planRequestCallsTheToolWithTheUsersTokenAndReturnsAttachments() {
        model.setScript(ScriptedChatModel.callToolThenReport("propose_shipment_plan",
                "{\"date\":\"yarın\",\"city\":\"İzmir\"}"));

        MvcTestResult result = chat(bearer("sevkiyat", UserRole.DISPATCHER, "token-sevkiyat"),
                null, "Yarın teslim edilecek İzmir siparişlerini planla");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.reply").isEqualTo("Sonuç: " + PLAN_RESULT);
        assertThat(result).bodyJson().extractingPath("$.conversationId").asString().isNotBlank();
        assertThat(result).bodyJson().extractingPath("$.attachments").isEqualTo(List.of(
                Map.of("type", "SHIPMENT_PLAN", "id", 41),
                Map.of("type", "PENDING_ACTION", "id", 7)));
        assertThat(MCP.calledTools()).containsExactly("propose_shipment_plan");
        assertThat(MCP.authorizationHeaders()).isNotEmpty().containsOnly("Bearer token-sevkiyat");

        Prompt first = model.prompts().getFirst();
        assertThat(ScriptedChatModel.toolNames(first))
                .containsExactlyInAnyOrder("propose_shipment_plan", "list_orders", "approve_plan");
        String system = ((SystemMessage) first.getInstructions().getFirst()).getText();
        assertThat(system).contains("Sen DepoPilot'sun", "Sevkiyat sorumlusu", FakeMcpServer.INSTRUCTIONS)
                .doesNotContain("token-sevkiyat");
    }

    @Test
    void memoryKeepsOnlyQuestionsAndAnswersOfTheSameUsersConversation() {
        model.setScript(ScriptedChatModel.callToolThenReport("list_orders", "{}"));
        assertThat(chat(bearer("mudur", UserRole.MANAGER, "token-mudur"), "konusma-1", "Siparişler ne durumda?"))
                .hasStatusOk();

        model.setScript(ScriptedChatModel.reply("Başka bir şey var mı?"));
        model.reset();
        assertThat(chat(bearer("mudur", UserRole.MANAGER, "token-mudur"), "konusma-1", "Teşekkürler"))
                .hasStatusOk();
        List<Message> withHistory = model.prompts().getFirst().getInstructions();
        assertThat(withHistory).extracting(Message::getClass).containsExactly(SystemMessage.class,
                UserMessage.class, AssistantMessage.class, UserMessage.class);
        assertThat(withHistory.get(1).getText()).isEqualTo("Siparişler ne durumda?");
        assertThat(((AssistantMessage) withHistory.get(2)).hasToolCalls()).isFalse();
        assertThat(withHistory.get(2).getText()).startsWith("Sonuç: ");

        model.reset();
        assertThat(chat(bearer("sevkiyat", UserRole.DISPATCHER, "token-sevkiyat"), "konusma-1", "Merhaba"))
                .hasStatusOk();
        assertThat(model.prompts().getFirst().getInstructions())
                .as("başka kullanıcı aynı conversationId ile belleği göremez")
                .extracting(Message::getClass).containsExactly(SystemMessage.class, UserMessage.class);
    }

    @Test
    void serverErrorIsPassedToTheModelAndNoAttachmentIsAdded() {
        model.setScript(ScriptedChatModel.callToolThenReport("approve_plan", "{\"planId\":41}"));

        MvcTestResult result = chat(bearer("toplayici1", UserRole.PICKER, "token-toplayici"), null, "Planı onayla");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.reply")
                .isEqualTo("Sonuç: {\"error\":\"Bu işlem için yetkiniz yok.\"}");
        assertThat(result).bodyJson().extractingPath("$.attachments").isEqualTo(List.of());
    }

    @Test
    void tokenRejectedByTheServerReturns401() {
        MvcTestResult result = chat(bearer("eski", UserRole.MANAGER, FakeMcpServer.REJECTED_TOKEN), null, "Merhaba");

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo(McpAuthorizationException.MESSAGE);
        assertThat(model.prompts()).as("model çağrılmaz").isEmpty();
    }

    @Test
    void runawayToolLoopIsStopped() {
        model.setScript(prompt -> ScriptedChatModel.toolCall("list_orders", "{}"));

        MvcTestResult result = chat(bearer("mudur", UserRole.MANAGER, "token-mudur"), null, "Siparişler");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.detail")
                .isEqualTo("Bu istek çok fazla adım gerektirdi. Lütfen soruyu daraltıp tekrar deneyin.");
        assertThat(MCP.calledTools()).hasSize(8);
    }

    @Test
    void modelFailureReturns502WithoutLeakingDetails() throws Exception {
        model.setScript(prompt -> {
            throw new IllegalStateException("sağlayıcı hatası: gizli ayrıntı");
        });

        MvcTestResult result = chat(bearer("mudur", UserRole.MANAGER, "token-mudur"), "konusma-hata", "Merhaba");

        assertThat(result).hasStatus(HttpStatus.BAD_GATEWAY);
        assertThat(result).bodyJson().extractingPath("$.detail")
                .isEqualTo("Dil modeline şu anda ulaşılamıyor. Lütfen biraz sonra tekrar deneyin.");
        assertThat(result.getResponse().getContentAsString()).doesNotContain("gizli ayrıntı");

        model.setScript(ScriptedChatModel.reply("Tamam."));
        model.reset();
        chat(bearer("mudur", UserRole.MANAGER, "token-mudur"), "konusma-hata", "Tekrar");
        assertThat(model.prompts().getFirst().getInstructions())
                .as("başarısız istek belleğe yazılmaz")
                .extracting(Message::getClass).containsExactly(SystemMessage.class, UserMessage.class);
    }

    @Test
    void invalidRequestsAreRejectedInTurkish() {
        RequestPostProcessor user = bearer("mudur", UserRole.MANAGER, "token-mudur");

        assertThat(chat(user, null, "   ")).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.detail").isEqualTo("Mesaj boş olamaz.");
        assertThat(chat(user, null, "a".repeat(ChatRequest.MAX_MESSAGE_LENGTH + 1)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.detail").isEqualTo("Mesaj en fazla 2000 karakter olabilir.");
        assertThat(chat(user, "../başka", "Merhaba")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(mvc.post().uri("/api/chat").with(user).contentType(MediaType.APPLICATION_JSON).content("{"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.detail").isEqualTo("İstek gövdesi okunamadı; geçerli bir JSON gönderin.");
        assertThat(model.prompts()).isEmpty();
    }

    @Test
    void requestWithoutTokenIsRejected() {
        assertThat(mvc.post().uri("/api/chat").contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"x\"}"))
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(model.prompts()).isEmpty();
    }

    private MvcTestResult chat(RequestPostProcessor user, String conversationId, String message) {
        Map<String, String> body = conversationId == null
                ? Map.of("message", message)
                : Map.of("conversationId", conversationId, "message", message);
        return mvc.post().uri("/api/chat")
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(body))
                .exchange();
    }
}
