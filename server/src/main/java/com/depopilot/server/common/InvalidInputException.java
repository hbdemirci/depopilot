package com.depopilot.server.common;

/**
 * Kullanıcı ya da model girdisi geçersiz olduğunda fırlatılır. Mesaj Türkçedir ve olduğu gibi gösterilir
 * (REST'te 400, MCP'de {@code isError} sonucu). Kütüphanelerin İngilizce {@link IllegalArgumentException}
 * mesajlarından ayırt etmek için ayrı tiptir.
 */
public class InvalidInputException extends IllegalArgumentException {

    public InvalidInputException(String message) {
        super(message);
    }
}
