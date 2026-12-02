package com.depopilot.server.simulator;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Uygulamanın tek zaman kaynağı: gerçek saat + ayarlanabilir ileri sarma miktarı.
 * Demo sırasında zamanı ileri sarmak için kullanılır; üretimde ofset sıfırdır.
 * Kod {@code LocalDateTime.now()} yerine daima bu saati kullanır.
 */
public class SimulationClock extends Clock {

    private final Clock base;
    private final AtomicReference<Duration> offset;

    public SimulationClock(Clock base) {
        this(base, new AtomicReference<>(Duration.ZERO));
    }

    private SimulationClock(Clock base, AtomicReference<Duration> offset) {
        this.base = base;
        this.offset = offset;
    }

    @Override
    public ZoneId getZone() {
        return base.getZone();
    }

    /** Aynı ofseti paylaşan, farklı saat dilimli görünüm. */
    @Override
    public Clock withZone(ZoneId zone) {
        return new SimulationClock(base.withZone(zone), offset);
    }

    @Override
    public Instant instant() {
        return base.instant().plus(offset.get());
    }

    public void advance(Duration amount) {
        if (amount.isNegative()) {
            throw new IllegalArgumentException("Zaman geri sarılamaz");
        }
        offset.accumulateAndGet(amount, Duration::plus);
    }

    public void reset() {
        offset.set(Duration.ZERO);
    }

    public Duration offset() {
        return offset.get();
    }

    public LocalDateTime now() {
        return LocalDateTime.now(this);
    }

    public LocalDate today() {
        return LocalDate.now(this);
    }
}
