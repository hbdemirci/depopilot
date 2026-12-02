package com.depopilot.server.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SimulationClockTest {

    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");
    private final SimulationClock clock = new SimulationClock(
            Clock.fixed(Instant.parse("2026-12-03T05:00:00Z"), ISTANBUL));

    @Test
    void reportsLocalTimeInIstanbul() {
        assertThat(clock.now()).isEqualTo(LocalDateTime.of(2026, 12, 3, 8, 0));
        assertThat(LocalDateTime.now(clock)).isEqualTo(clock.now());
    }

    @Test
    void advancesAndResets() {
        clock.advance(Duration.ofHours(18));
        assertThat(clock.now()).isEqualTo(LocalDateTime.of(2026, 12, 4, 2, 0));
        assertThat(clock.today()).hasDayOfMonth(4);
        assertThat(clock.offset()).isEqualTo(Duration.ofHours(18));
        clock.reset();
        assertThat(clock.now()).isEqualTo(LocalDateTime.of(2026, 12, 3, 8, 0));
    }

    @Test
    void zonedViewSharesOffset() {
        Clock utc = clock.withZone(ZoneOffset.UTC);
        clock.advance(Duration.ofMinutes(30));
        assertThat(utc.instant()).isEqualTo(Instant.parse("2026-12-03T05:30:00Z"));
    }

    @Test
    void cannotGoBackInTime() {
        assertThatThrownBy(() -> clock.advance(Duration.ofMinutes(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
