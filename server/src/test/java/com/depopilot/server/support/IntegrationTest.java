package com.depopilot.server.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Gerçek PostgreSQL üzerinde çalışan entegrasyon testleri için taban sınıf.
 * Tüm alt sınıflar aynı Spring context'ini ve aynı veritabanını paylaşır.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestData.class)
public abstract class IntegrationTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.ConnectionInfo db = TestDatabase.get();
        registry.add("spring.datasource.url", db::jdbcUrl);
        registry.add("spring.datasource.username", db::username);
        registry.add("spring.datasource.password", db::password);
        // Süre dolumu işi testlerde çalışmaz: saat ileri sarılınca testin kendisi karar verir (ApprovalFlowTest).
        registry.add("depopilot.approval.expiry-check-interval", () -> "PT24H");
    }
}
