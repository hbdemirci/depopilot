package com.depopilot.assistant.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import tools.jackson.databind.json.JsonMapper;

/** Tool sonuçlarındaki {@code refs} → yanıt ekleri (spec 11'deki dekoratör). */
class AttachmentCollectorTest {

    private final AttachmentCollector collector = new AttachmentCollector(JsonMapper.builder().build());

    @Test
    void collectsRefsInOrderAndOnlyOncePerRecord() {
        collector.collectFrom("""
                {"planId": 41, "refs": [
                  {"type": "SHIPMENT_PLAN", "id": 41},
                  {"type": "PENDING_ACTION", "id": 7}
                ]}""");
        collector.collectFrom("""
                {"items": [], "refs": [
                  {"type": "ORDER", "id": 5, "key": "SP-10423"},
                  {"type": "SHIPMENT_PLAN", "id": 41}
                ]}""");

        assertThat(collector.attachments()).containsExactly(
                new Attachment("SHIPMENT_PLAN", 41, null),
                new Attachment("PENDING_ACTION", 7, null),
                new Attachment("ORDER", 5, "SP-10423"));
    }

    @Test
    void ignoresResultsWithoutValidRefs() {
        collector.collectFrom("{\"error\": \"Bu işlem için yetkiniz yok.\"}");
        collector.collectFrom("düz metin");
        collector.collectFrom("");
        collector.collectFrom("[1, 2]");
        collector.collectFrom("{\"refs\": {\"type\": \"ORDER\", \"id\": 1}}");
        collector.collectFrom("""
                {"refs": [{"type": "ORDER"}, {"id": 3}, {"type": 4, "id": 5}, {"type": "ORDER", "id": "6"},
                          {"type": "ORDER", "id": 1.5}]}""");

        assertThat(collector.attachments()).isEmpty();
    }

    @Test
    void decoratorPassesTheResultToTheModelUnchanged() {
        String result = "{\"refs\": [{\"type\": \"PICK_LIST\", \"id\": 3}], \"note\": \"değişmez\"}";
        ToolCallback delegate = new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder().name("get_pick_list").description("d").inputSchema("{}").build();
            }

            @Override
            public String call(String toolInput) {
                return result;
            }

            @Override
            public String call(String toolInput, ToolContext toolContext) {
                return result;
            }
        };

        ToolCallback decorated = new AttachmentCollectingToolCallback(delegate, collector);

        assertThat(decorated.call("{}")).isEqualTo(result);
        assertThat(decorated.getToolDefinition().name()).isEqualTo("get_pick_list");
        assertThat(collector.attachments()).isEqualTo(List.of(new Attachment("PICK_LIST", 3, null)));
    }
}
