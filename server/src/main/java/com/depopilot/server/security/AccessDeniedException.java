package com.depopilot.server.security;

/** Kullanıcının rolü işleme yetmediğinde fırlatılır; mesaj Türkçe ve kullanıcıya gösterilebilir. */
public class AccessDeniedException extends RuntimeException {

    public AccessDeniedException(String message) {
        super(message);
    }
}
