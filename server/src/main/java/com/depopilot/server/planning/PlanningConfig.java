package com.depopilot.server.planning;

import com.depopilot.server.optimization.routing.ShipmentPlanner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OptimizationProperties.class)
class PlanningConfig {

    /** Saf Java planlayıcı; durumsuzdur ve eşzamanlı isteklerde paylaşılabilir. */
    @Bean
    ShipmentPlanner shipmentPlanner(OptimizationProperties properties) {
        return new ShipmentPlanner(properties.routingSettings());
    }
}
