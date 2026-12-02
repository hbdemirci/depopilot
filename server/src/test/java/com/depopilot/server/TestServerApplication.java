package com.depopilot.server;

import com.depopilot.server.support.TestDatabase;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.SpringApplication;

/**
 * Yerel geliştirme için server'ı geçici bir PostgreSQL ile başlatır (Docker varsa Testcontainers,
 * yoksa embedded PostgreSQL). Çalıştırma: {@code mvnw -pl server spring-boot:test-run}
 */
public class TestServerApplication {

    public static void main(String[] args) {
        TestDatabase.ConnectionInfo db = TestDatabase.get();
        List<String> allArgs = new ArrayList<>(Arrays.asList(args));
        allArgs.add("--spring.datasource.url=" + db.jdbcUrl());
        allArgs.add("--spring.datasource.username=" + db.username());
        allArgs.add("--spring.datasource.password=" + db.password());
        SpringApplication.from(ServerApplication::main).run(allArgs.toArray(String[]::new));
    }
}
