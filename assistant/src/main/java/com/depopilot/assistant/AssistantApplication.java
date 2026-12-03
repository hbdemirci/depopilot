package com.depopilot.assistant;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Sohbet servisi. LLM ile konuşur ve server'a yalnızca MCP üzerinden, isteği yapan kullanıcının token'ıyla bağlanır
 * (spec 4.1, 9.3; ADR-008). Veritabanı yoktur.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class AssistantApplication {

    public static void main(String[] args) {
        SpringApplication.run(AssistantApplication.class, args);
    }

    /**
     * Gerçek saat. Asistanın iş verisi yoktur; saat yalnızca token süresi ve MCP oturumlarının boşta kalma süresi
     * içindir (sunucudaki simülasyon saatiyle ilgisi yok, ADR-006 #5).
     */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
