package com.depopilot.server.simulator;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties({SeedProperties.class, SimulatorProperties.class})
public class SimulationConfig {

    /** Hem {@link Clock} hem {@link SimulationClock} olarak enjekte edilebilir. */
    @Bean
    SimulationClock simulationClock(@Value("${depopilot.time-zone:Europe/Istanbul}") ZoneId zone) {
        return new SimulationClock(Clock.system(zone));
    }
}
