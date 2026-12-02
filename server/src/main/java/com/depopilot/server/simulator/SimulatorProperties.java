package com.depopilot.server.simulator;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Sipariş üretici ayarları.
 *
 * @param enabled      zamanlanmış üretim açık mı
 * @param interval     iki üretim arasındaki süre (ör. {@code PT60S})
 * @param ordersPerTick her üretimde kaç sipariş
 * @param randomSeed   üreticinin tohumu (demo reset sonrası aynı sipariş dizisi)
 */
@ConfigurationProperties("depopilot.simulator")
public record SimulatorProperties(boolean enabled, Duration interval, Integer ordersPerTick, Long randomSeed) {

    public SimulatorProperties {
        interval = interval == null ? Duration.ofSeconds(60) : interval;
        ordersPerTick = ordersPerTick == null ? 1 : ordersPerTick;
        randomSeed = randomSeed == null ? 7L : randomSeed;
    }
}
