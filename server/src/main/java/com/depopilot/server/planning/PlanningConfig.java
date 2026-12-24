package com.depopilot.server.planning;

import com.depopilot.server.optimization.geo.DistanceCalculator;
import com.depopilot.server.optimization.geo.RoadDistances;
import com.depopilot.server.optimization.geo.RoadNetwork;
import com.depopilot.server.optimization.routing.ShipmentPlanner;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OptimizationProperties.class)
class PlanningConfig {

    /** Planlama, harita ve teslimat simülasyonu aynı mesafe kaynağını kullanır. */
    @Bean
    RoadDistances roadDistances(OptimizationProperties properties) throws IOException {
        if (properties.roadNetwork() == null) {
            return new DistanceCalculator(properties.roadFactor());
        }
        try (InputStream file = properties.roadNetwork().getInputStream()) {
            return RoadNetwork.read(file, properties.roadFactor());
        }
    }

    /** Saf Java planlayıcı; durumsuzdur ve eşzamanlı isteklerde paylaşılabilir. */
    @Bean
    ShipmentPlanner shipmentPlanner(OptimizationProperties properties, RoadDistances roads) {
        return new ShipmentPlanner(properties.routingSettings(), roads);
    }
}
