package com.depopilot.server.support;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Testler ve yerel geliştirme için JVM başına tek bir PostgreSQL 16 örneği sağlar.
 *
 * <p>Mod {@code depopilot.test.db} sistem özelliğiyle seçilir:
 * <ul>
 *   <li>{@code auto} (varsayılan): Docker varsa Testcontainers, yoksa embedded PostgreSQL</li>
 *   <li>{@code testcontainers}: Docker zorunlu (CI bu modu kullanır)</li>
 *   <li>{@code embedded}: Docker olsa bile embedded PostgreSQL</li>
 * </ul>
 * Bkz. docs/adr/002-test-veritabani.md
 */
public final class TestDatabase {

    public static final String POSTGRES_IMAGE = "postgres:16-alpine";

    private static final Logger log = LoggerFactory.getLogger(TestDatabase.class);
    private static volatile ConnectionInfo connection;

    public record ConnectionInfo(String jdbcUrl, String username, String password, String mode) {
    }

    private TestDatabase() {
    }

    /**
     * Aynı PostgreSQL sunucusunda ayrı bir veritabanı döner (yoksa oluşturur). Seed'li testler bu sayede
     * boş veritabanı bekleyen testleri etkilemez.
     */
    public static synchronized ConnectionInfo database(String name) {
        if (!name.matches("[a-z_][a-z0-9_]*")) {
            throw new IllegalArgumentException("Geçersiz veritabanı adı: " + name);
        }
        ConnectionInfo base = get();
        try (Connection c = DriverManager.getConnection(base.jdbcUrl(), base.username(), base.password());
                Statement s = c.createStatement()) {
            try (ResultSet rs = s.executeQuery("select 1 from pg_database where datname = '" + name + "'")) {
                if (!rs.next()) {
                    s.execute("create database " + name);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Test veritabanı oluşturulamadı: " + name, e);
        }
        String url = base.jdbcUrl().replaceFirst("(jdbc:postgresql://[^/]+/)[^?]*", "$1" + name);
        return new ConnectionInfo(url, base.username(), base.password(), base.mode());
    }

    public static ConnectionInfo get() {
        ConnectionInfo current = connection;
        if (current == null) {
            synchronized (TestDatabase.class) {
                current = connection;
                if (current == null) {
                    current = start();
                    connection = current;
                }
            }
        }
        return current;
    }

    private static ConnectionInfo start() {
        String mode = System.getProperty("depopilot.test.db", "auto");
        return switch (mode) {
            case "testcontainers" -> {
                if (!isDockerAvailable()) {
                    throw new IllegalStateException(
                            "depopilot.test.db=testcontainers seçildi ancak Docker bulunamadı.");
                }
                yield startContainer();
            }
            case "embedded" -> startEmbedded();
            case "auto" -> isDockerAvailable() ? startContainer() : startEmbedded();
            default -> throw new IllegalArgumentException("Bilinmeyen depopilot.test.db değeri: " + mode);
        };
    }

    private static boolean isDockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (RuntimeException e) {
            return false;
        }
    }

    @SuppressWarnings("resource") // Testcontainers Ryuk konteyneri JVM bitince temizler
    private static ConnectionInfo startContainer() {
        PostgreSQLContainer container = new PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE));
        container.start();
        log.info("Test veritabanı: Testcontainers ({})", POSTGRES_IMAGE);
        return new ConnectionInfo(container.getJdbcUrl(), container.getUsername(), container.getPassword(),
                "testcontainers");
    }

    private static ConnectionInfo startEmbedded() {
        try {
            EmbeddedPostgres postgres = EmbeddedPostgres.builder()
                    // Türkçe Windows'ta sistem yereli "Turkish_Türkiye.1254" ASCII dışı karakter içerdiği
                    // için initdb reddediyor; yerelden bağımsız C locale + UTF-8 kullanılır.
                    .setLocaleConfig("locale", "C")
                    .setServerConfig("timezone", "Europe/Istanbul")
                    .start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    postgres.close();
                } catch (IOException ignored) {
                    // JVM kapanırken temizlik hatası önemsiz
                }
            }, "embedded-postgres-shutdown"));
            log.warn("Docker bulunamadı; test veritabanı: embedded PostgreSQL (port {})", postgres.getPort());
            return new ConnectionInfo(postgres.getJdbcUrl("postgres", "postgres"), "postgres", "postgres",
                    "embedded");
        } catch (IOException e) {
            throw new UncheckedIOException("Embedded PostgreSQL başlatılamadı", e);
        }
    }
}
