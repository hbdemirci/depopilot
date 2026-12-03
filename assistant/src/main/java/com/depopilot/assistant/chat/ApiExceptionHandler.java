package com.depopilot.assistant.chat;

import com.depopilot.assistant.mcp.McpAuthorizationException;
import com.depopilot.assistant.mcp.McpConnectionException;
import java.util.stream.Collectors;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Sohbet hatalarını Türkçe mesajlı RFC 9457 ProblemDetail yanıtlarına çevirir (sunucudaki gibi). */
@RestControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler(ChatFailureException.class)
    ProblemDetail handleChatFailure(ChatFailureException e) {
        return switch (e.reason()) {
            case NOT_CONFIGURED -> problem(HttpStatus.SERVICE_UNAVAILABLE, "Asistan kullanılamıyor", e.getMessage());
            case MODEL_FAILED -> problem(HttpStatus.BAD_GATEWAY, "Dil modeli yanıt vermedi", e.getMessage());
            case TOO_MANY_STEPS -> problem(HttpStatus.UNPROCESSABLE_CONTENT, "İstek tamamlanamadı", e.getMessage());
        };
    }

    @ExceptionHandler(McpConnectionException.class)
    ProblemDetail handleMcpConnection(McpConnectionException e) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Sunucuya ulaşılamıyor", e.getMessage());
    }

    @ExceptionHandler(McpAuthorizationException.class)
    ResponseEntity<ProblemDetail> handleMcpAuthorization(McpAuthorizationException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"")
                .body(problem(HttpStatus.UNAUTHORIZED, "Kimlik doğrulama gerekli", e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handleInvalidBody(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .distinct()
                .collect(Collectors.joining(" "));
        return problem(HttpStatus.BAD_REQUEST, "Geçersiz istek", detail.isBlank() ? "İstek gövdesi geçersiz." : detail);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handleUnreadableBody(HttpMessageNotReadableException e) {
        return problem(HttpStatus.BAD_REQUEST, "Geçersiz istek", "İstek gövdesi okunamadı; geçerli bir JSON gönderin.");
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
