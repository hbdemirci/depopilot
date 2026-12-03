package com.depopilot.server.simulator;

import com.depopilot.server.simulator.DeliverySimulator.DeliveryReport;
import com.depopilot.server.simulator.DemoDataService.SeedSummary;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Demo yönetimi: veritabanı reset, simülasyon saati, elle sipariş üretme ve teslimat simülasyonu.
 * Yalnızca {@code dev} ve {@code demo} profillerinde vardır; yalnızca MANAGER (SecurityConfig).
 * Saat ileri sarılınca teslimat simülasyonu da hemen ilerletilir (demo profilinde zamanlanmış çalışma kapalıdır).
 */
@RestController
@RequestMapping("/api/admin")
@Profile({"dev", "demo"})
class AdminDemoController {

    private static final long MAX_ADVANCE_MINUTES = 7 * 24 * 60;
    private static final int MAX_GENERATED_ORDERS = 50;

    private final DemoDataService demoData;
    private final SimulationClock clock;
    private final OrderGenerator orderGenerator;
    private final DeliverySimulator deliveries;

    AdminDemoController(DemoDataService demoData, SimulationClock clock, OrderGenerator orderGenerator,
            DeliverySimulator deliveries) {
        this.demoData = demoData;
        this.clock = clock;
        this.orderGenerator = orderGenerator;
        this.deliveries = deliveries;
    }

    record ClockView(LocalDateTime now, long offsetMinutes) {
    }

    /** İleri sarma sonucu: yeni saat ve teslimat simülasyonunun bu sürede ilerlettikleri. */
    record AdvanceView(LocalDateTime now, long offsetMinutes, DeliveryReport deliveries) {
    }

    record GeneratedOrders(List<String> orderNos) {
    }

    @PostMapping("/demo/reset")
    SeedSummary reset() {
        return demoData.reset();
    }

    @GetMapping("/clock")
    ClockView clock() {
        return new ClockView(clock.now(), clock.offset().toMinutes());
    }

    @PostMapping("/clock/advance")
    AdvanceView advance(@RequestParam long minutes) {
        if (minutes < 1 || minutes > MAX_ADVANCE_MINUTES) {
            throw new IllegalArgumentException("İleri sarma 1 ile %d dakika arasında olmalı".formatted(
                    MAX_ADVANCE_MINUTES));
        }
        clock.advance(Duration.ofMinutes(minutes));
        DeliveryReport report = deliveries.advance();
        return new AdvanceView(clock.now(), clock.offset().toMinutes(), report);
    }

    @PostMapping("/clock/reset")
    ClockView resetClock() {
        clock.reset();
        return clock();
    }

    @PostMapping("/simulator/orders")
    GeneratedOrders generateOrders(@RequestParam(defaultValue = "1") int count) {
        if (count < 1 || count > MAX_GENERATED_ORDERS) {
            throw new IllegalArgumentException("Sipariş sayısı 1 ile %d arasında olmalı".formatted(
                    MAX_GENERATED_ORDERS));
        }
        return new GeneratedOrders(orderGenerator.generate(count));
    }

    /** Teslimat simülasyonunu şimdiki simülasyon saatine göre bir kez ilerletir. */
    @PostMapping("/simulator/deliveries")
    DeliveryReport advanceDeliveries() {
        return deliveries.advance();
    }
}
