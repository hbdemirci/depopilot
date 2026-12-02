package com.depopilot.server.simulator;

import com.depopilot.server.simulator.seed.SeedData;
import com.depopilot.server.simulator.seed.SeedGenerator;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Seed yükleme ve demo reset. Aynı tohum ve aynı gün için reset her zaman aynı veritabanı içeriğini üretir. */
@Service
public class DemoDataService {

    private static final Logger log = LoggerFactory.getLogger(DemoDataService.class);

    private final SeedLoader loader;
    private final SeedProperties properties;
    private final SimulationClock clock;
    private final OrderGenerator orderGenerator;

    public DemoDataService(SeedLoader loader, SeedProperties properties, SimulationClock clock,
            OrderGenerator orderGenerator) {
        this.loader = loader;
        this.properties = properties;
        this.clock = clock;
        this.orderGenerator = orderGenerator;
    }

    public record SeedSummary(LocalDate referenceDate, long randomSeed, int products, int locations, int stocks,
            int vehicles, int customers, int orders, int users) {
    }

    /** Veritabanı boşsa seed yükler; doluysa dokunmaz. */
    @Transactional
    public synchronized boolean seedIfEmpty() {
        if (!loader.isEmpty()) {
            log.info("Veritabanında veri var; seed atlandı.");
            return false;
        }
        SeedSummary summary = load();
        log.info("Seed yüklendi: {}", summary);
        return true;
    }

    /** Tüm verileri silip sabit tohumlu demo senaryosunu yeniden yükler; simülasyon saatini sıfırlar. */
    @Transactional
    public synchronized SeedSummary reset() {
        loader.truncateAll();
        clock.reset();
        orderGenerator.reset();
        SeedSummary summary = load();
        log.info("Demo verisi sıfırlandı: {}", summary);
        return summary;
    }

    private SeedSummary load() {
        SeedData data = SeedGenerator.generate(properties.randomSeed(), clock.today());
        if (!properties.hasDemoUserPassword()) {
            log.warn("DEMO_USER_PASSWORD tanımlı değil; demo kullanıcıları oluşturulmadı.");
        }
        int users = loader.load(data, properties.demoUserPassword());
        return new SeedSummary(data.referenceDate(), properties.randomSeed(), data.products().size(),
                data.locations().size(), data.stocks().size(), data.vehicles().size(), data.customers().size(),
                data.orders().size(), users);
    }
}
