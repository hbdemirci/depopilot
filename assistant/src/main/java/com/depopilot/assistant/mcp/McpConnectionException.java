package com.depopilot.assistant.mcp;

/** Sunucuya MCP üzerinden ulaşılamadı (ağ, zaman aşımı, protokol). Kullanıcıya 503 olarak döner. */
public class McpConnectionException extends RuntimeException {

    public static final String MESSAGE = "DepoPilot sunucusuna şu anda ulaşılamıyor. Lütfen biraz sonra tekrar deneyin.";

    public McpConnectionException(Throwable cause) {
        super(MESSAGE, cause);
    }
}
