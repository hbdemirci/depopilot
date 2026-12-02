package com.depopilot.server.simulator;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

/** {@code depopilot.seed.enabled=true} iken uygulama açılışında boş veritabanına seed yükler. */
@Component
@ConditionalOnBooleanProperty("depopilot.seed.enabled")
class SeedOnStartup implements ApplicationRunner {

    private final DemoDataService demoData;

    SeedOnStartup(DemoDataService demoData) {
        this.demoData = demoData;
    }

    @Override
    public void run(ApplicationArguments args) {
        demoData.seedIfEmpty();
    }
}
