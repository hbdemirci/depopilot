package com.depopilot.assistant.mcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tek bir sohbet isteği boyunca çağrılan tool'ların sonuçlarındaki {@code refs} kayıtlarını toplar. Sıra korunur,
 * aynı (tür, kimlik) bir kez yer alır. İstek başına yeni bir örnek oluşturulur; tool'lar paralel çağrılsa da güvenlidir.
 */
public final class AttachmentCollector {

    private final JsonMapper json;
    private final Map<String, Attachment> attachments = new LinkedHashMap<>();

    public AttachmentCollector(JsonMapper json) {
        this.json = json;
    }

    /** Tool sonucu JSON nesnesi değilse veya {@code refs} içermiyorsa hiçbir şey eklenmez. */
    public void collectFrom(String toolResult) {
        if (toolResult == null || toolResult.isBlank()) {
            return;
        }
        JsonNode root;
        try {
            root = json.readTree(toolResult);
        } catch (JacksonException e) {
            return;
        }
        JsonNode refs = root.path("refs");
        if (!refs.isArray()) {
            return;
        }
        for (JsonNode ref : refs) {
            JsonNode type = ref.path("type");
            JsonNode id = ref.path("id");
            if (!type.isString() || !id.isIntegralNumber()) {
                continue;
            }
            JsonNode key = ref.path("key");
            add(new Attachment(type.asString(), id.asLong(), key.isString() ? key.asString() : null));
        }
    }

    private synchronized void add(Attachment attachment) {
        attachments.putIfAbsent(attachment.type() + ":" + attachment.id(), attachment);
    }

    public synchronized List<Attachment> attachments() {
        return List.copyOf(attachments.values());
    }
}
