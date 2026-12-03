package com.depopilot.server.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Demo seed verisi yüklenmiş ayrı bir veritabanında ({@value #DATABASE}) çalışan testler için taban sınıf.
 * {@code demo} profili aktiftir: seed açık, sipariş üretici kapalı, /api/admin/** mevcut.
 * Veriyi değiştiren testler önce {@code DemoDataService.reset()} çağırmalıdır.
 * OR-Tools süre sınırı yüksek tutulur; arama her zaman çözüm sayısı sınırında durur ve sonuç yavaş makinede de
 * deterministiktir.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
public abstract class SeededIntegrationTest {

    public static final String DATABASE = "depopilot_seeded";
    public static final String DEMO_PASSWORD = "test-sifre";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.ConnectionInfo db = TestDatabase.database(DATABASE);
        registry.add("spring.datasource.url", db::jdbcUrl);
        registry.add("spring.datasource.username", db::username);
        registry.add("spring.datasource.password", db::password);
        registry.add("depopilot.seed.demo-user-password", () -> DEMO_PASSWORD);
        registry.add("depopilot.optimization.time-limit", () -> "PT60S");
        // Süre dolumu işi testlerde çalışmaz: saat ileri sarılınca testin kendisi karar verir (ApprovalFlowTest).
        registry.add("depopilot.approval.expiry-check-interval", () -> "PT24H");
    }
}
