package com.depopilot.server.common;

/**
 * İstek biçim olarak geçerli ama kaydın güncel durumuyla çelişiyor: talep zaten karara bağlanmış, plan bayatlamış,
 * raftaki stok yetmiyor gibi. Mesaj Türkçedir ve olduğu gibi gösterilir (REST'te 409). {@link InvalidInputException}
 * alt tipidir; MCP tool'larında da Türkçe {@code isError} sonucu olarak modele gider.
 */
public class ConflictException extends InvalidInputException {

    public ConflictException(String message) {
        super(message);
    }
}
