package com.depopilot.assistant;

import com.depopilot.assistant.demo.DemoChatModel;
import com.depopilot.assistant.demo.DemoScript;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Asistanı LLM anahtarı olmadan, anahtar kelimeli demo betiğiyle ({@link DemoScript}) başlatır; web arayüzünü
 * tarayıcıda denemek için (ADR-009). Sunucu açık olmalı. Çalıştırma: {@code mvnw -pl assistant spring-boot:test-run}.
 * Gerçek model için sağlayıcı profiliyle {@code spring-boot:run} kullanılır.
 */
public class TestAssistantApplication {

    public static void main(String[] args) {
        SpringApplication.from(AssistantApplication::main).with(DemoModel.class).run(args);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class DemoModel {

        @Bean
        ChatModel demoChatModel() {
            return new DemoChatModel();
        }
    }
}
