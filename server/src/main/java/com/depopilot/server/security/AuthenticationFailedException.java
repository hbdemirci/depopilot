package com.depopilot.server.security;

/** Giriş başarısız (401). Mesaj Türkçe ve kullanıcıya gösterilebilir. */
public class AuthenticationFailedException extends RuntimeException {

    public AuthenticationFailedException(String message) {
        super(message);
    }
}
