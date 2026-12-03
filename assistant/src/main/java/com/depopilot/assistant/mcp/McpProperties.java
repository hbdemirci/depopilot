package com.depopilot.assistant.mcp;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Sunucunun MCP uç noktası ve kullanıcı başına MCP oturumlarının ömrü (ADR-008).
 *
 * @param serverUrl sunucunun kök adresi, ör. {@code http://localhost:8080}
 * @param endpoint Streamable HTTP uç noktası ({@code /mcp})
 * @param requestTimeout tek bir MCP isteğinin üst sınırı; plan önerisi OR-Tools çalıştırdığı için cömert
 * @param initializationTimeout {@code initialize} el sıkışmasının üst sınırı
 * @param idleTimeout bu süre kullanılmayan oturum kapatılır (token süresi dolunca da kapanır)
 * @param maxSessions aynı anda açık tutulacak en fazla oturum; aşılırsa en uzun süredir kullanılmayan kapanır
 */
@Validated
@ConfigurationProperties("depopilot.assistant.mcp")
public record McpProperties(
        @NotBlank String serverUrl,
        @NotBlank String endpoint,
        @NotNull Duration requestTimeout,
        @NotNull Duration initializationTimeout,
        @NotNull Duration idleTimeout,
        @Positive int maxSessions) {
}
