package com.depopilot.server.simulator;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Seed ayarları.
 *
 * @param enabled         açılışta veritabanı boşsa seed yüklensin mi (dev/demo profillerinde açık)
 * @param randomSeed      deterministik veri üretimi için tohum; aynı tohum aynı veriyi üretir
 * @param demoUserPassword demo kullanıcılarının şifresi ({@code .env} → {@code DEMO_USER_PASSWORD});
 *                        boşsa kullanıcılar oluşturulmaz
 */
@ConfigurationProperties("depopilot.seed")
public record SeedProperties(boolean enabled, Long randomSeed, String demoUserPassword) {

    public static final long DEFAULT_RANDOM_SEED = 42L;

    public SeedProperties {
        randomSeed = randomSeed == null ? DEFAULT_RANDOM_SEED : randomSeed;
    }

    public boolean hasDemoUserPassword() {
        return demoUserPassword != null && !demoUserPassword.isBlank();
    }
}
