package com.depopilot.server.common;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Uygulamanın tek zaman kaynağı. Kod {@code LocalDateTime.now()} yerine daima bu {@link Clock}'u kullanır.
 */
@Configuration(proxyBeanMethods = false)
public class TimeConfig {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock clock(@Value("${depopilot.time-zone:Europe/Istanbul}") ZoneId zone) {
        return Clock.system(zone);
    }
}
