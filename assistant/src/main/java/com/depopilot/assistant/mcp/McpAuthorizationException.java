package com.depopilot.assistant.mcp;

/**
 * Sunucu, kullanıcının token'ını MCP isteğinde reddetti (HTTP 401/403). Asistan token'ı doğrulamış olsa da sunucu son
 * sözü söyler (ör. anahtar değişti); kullanıcıya 401 olarak döner.
 */
public class McpAuthorizationException extends RuntimeException {

    public static final String MESSAGE = "Sunucu oturumunuzu kabul etmedi. Lütfen yeniden giriş yapın.";

    public McpAuthorizationException(Throwable cause) {
        super(MESSAGE, cause);
    }
}
