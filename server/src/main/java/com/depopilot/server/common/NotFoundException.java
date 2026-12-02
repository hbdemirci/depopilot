package com.depopilot.server.common;

/** İstenen kayıt bulunamadığında fırlatılır; mesaj Türkçe ve kullanıcıya gösterilebilir olmalıdır. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
