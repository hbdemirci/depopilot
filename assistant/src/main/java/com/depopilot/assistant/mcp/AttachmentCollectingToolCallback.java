package com.depopilot.assistant.mcp;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

/**
 * Spec 11'deki ToolCallback dekoratörü: tool sonucunu modele değiştirmeden iletir, sonuçtaki {@code refs} kayıtlarını
 * isteğin {@link AttachmentCollector}'üne ekler. Ekler sunucunun ürettiği referanslardır, modelin metninden
 * çıkarılmaz; model bir kayıt uyduramaz.
 */
public final class AttachmentCollectingToolCallback implements ToolCallback {

    private final ToolCallback delegate;
    private final AttachmentCollector collector;

    public AttachmentCollectingToolCallback(ToolCallback delegate, AttachmentCollector collector) {
        this.delegate = delegate;
        this.collector = collector;
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return delegate.getToolMetadata();
    }

    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    @Override
    public String call(String toolInput, @Nullable ToolContext toolContext) {
        String result = delegate.call(toolInput, toolContext);
        collector.collectFrom(result);
        return result;
    }
}
