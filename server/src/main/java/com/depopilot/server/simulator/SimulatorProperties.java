package com.depopilot.server.simulator;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Simülatör ayarları: sipariş üretici ve teslimat simülasyonu.
 *
 * @param enabled            zamanlanmış üretim ve teslimat ilerletme açık mı
 * @param interval           iki çalışma arasındaki süre (ör. {@code PT60S})
 * @param ordersPerTick      her üretimde kaç sipariş
 * @param randomSeed         üreticinin tohumu (demo reset sonrası aynı sipariş dizisi)
 * @param departureHour      seferlerin teslim günü depodan en erken çıkış saati (0-23)
 * @param averageSpeedKmh    teslimat tahmini için ortalama araç hızı
 * @param serviceTimePerStop durak başına teslim süresi
 */
@ConfigurationProperties("depopilot.simulator")
public record SimulatorProperties(boolean enabled, Duration interval, Integer ordersPerTick, Long randomSeed,
        Integer departureHour, Double averageSpeedKmh, Duration serviceTimePerStop) {

    public SimulatorProperties {
        interval = interval == null ? Duration.ofSeconds(60) : interval;
        ordersPerTick = ordersPerTick == null ? 1 : ordersPerTick;
        randomSeed = randomSeed == null ? 7L : randomSeed;
        departureHour = departureHour == null ? 9 : departureHour;
        averageSpeedKmh = averageSpeedKmh == null ? 40.0 : averageSpeedKmh;
        serviceTimePerStop = serviceTimePerStop == null ? Duration.ofMinutes(10) : serviceTimePerStop;
        if (departureHour < 0 || departureHour > 23) {
            throw new IllegalArgumentException("depopilot.simulator.departure-hour 0-23 arasında olmalı");
        }
        if (!(averageSpeedKmh > 0)) {
            throw new IllegalArgumentException("depopilot.simulator.average-speed-kmh pozitif olmalı");
        }
    }
}
