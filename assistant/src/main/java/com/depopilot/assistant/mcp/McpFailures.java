package com.depopilot.assistant.mcp;

import io.modelcontextprotocol.client.transport.McpHttpClientTransportAuthorizationException;
import io.modelcontextprotocol.spec.McpTransportSessionNotFoundException;

/** MCP SDK'nın attığı istisnaları asistanın hata türlerine çevirir (SDK nedeni sarmalayabildiği için zincire bakar). */
final class McpFailures {

    private McpFailures() {
    }

    /** Sunucu yeniden başladı ve oturumu tanımıyor; SDK oturumu kendiliğinden yeniden kurar, istek tekrarlanabilir. */
    static boolean isSessionLost(Throwable e) {
        return hasCause(e, McpTransportSessionNotFoundException.class);
    }

    /** Taşıma hatası → 401 (sunucu token'ı reddetti) ya da 503 (sunucuya ulaşılamadı). */
    static RuntimeException translate(Throwable e) {
        if (e instanceof McpAuthorizationException || e instanceof McpConnectionException) {
            return (RuntimeException) e;
        }
        if (hasCause(e, McpHttpClientTransportAuthorizationException.class)) {
            return new McpAuthorizationException(e);
        }
        return new McpConnectionException(e);
    }

    static boolean hasCause(Throwable e, Class<? extends Throwable> type) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
            if (t.getCause() == t) {
                return false;
            }
        }
        return false;
    }
}
