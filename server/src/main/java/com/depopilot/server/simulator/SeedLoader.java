package com.depopilot.server.simulator;

import com.depopilot.server.simulator.seed.SeedData;
import com.depopilot.server.simulator.seed.SeedData.LineSeed;
import com.depopilot.server.simulator.seed.SeedData.OrderSeed;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Seed verisini JDBC batch ile sabit kimliklerle yazar (yaklaşık 3.000 satır, birkaç yüz milisaniye).
 * Çağıran taraf transaction'ı yönetir ({@link DemoDataService}).
 */
@Component
class SeedLoader {

    /** Seed'in kimlik verdiği tablolar; yükleme sonrası identity sayaçları bunlar için ilerletilir. */
    private static final List<String> SEEDED_TABLES = List.of("product", "location", "stock", "stock_movement",
            "customer", "customer_order", "order_line", "vehicle", "app_user");

    static final String SYSTEM_USER = "system";

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    SeedLoader(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    boolean isEmpty() {
        Long count = jdbc.queryForObject("select count(*) from product", Long.class);
        return count == null || count == 0;
    }

    /** Flyway geçmişi dışındaki tüm tabloları boşaltır (sonraki fazlarda eklenen tablolar dahil). */
    void truncateAll() {
        List<String> tables = jdbc.queryForList("""
                select table_name from information_schema.tables
                where table_schema = current_schema() and table_type = 'BASE TABLE'
                  and table_name <> 'flyway_schema_history'
                order by table_name
                """, String.class);
        if (!tables.isEmpty()) {
            String list = String.join(", ", tables.stream().map(t -> '"' + t + '"').toList());
            jdbc.execute("truncate table " + list + " restart identity cascade");
        }
    }

    /** @return oluşturulan demo kullanıcısı sayısı */
    int load(SeedData data, String demoUserPassword) {
        LocalDateTime inboundAt = data.referenceDate().minusDays(14).atTime(8, 0);

        jdbc.batchUpdate("""
                insert into product(id, sku, name, category, weight_kg, volume_m3, reorder_level)
                values (?, ?, ?, ?, ?, ?, ?)
                """, data.products().stream().map(p -> new Object[] {p.id(), p.sku(), p.name(), p.category().name(),
                p.weightKg(), p.volumeM3(), p.reorderLevel()}).toList());

        jdbc.batchUpdate("insert into location(id, code, aisle, bay, level, x, y) values (?, ?, ?, ?, ?, ?, ?)",
                data.locations().stream().map(l -> new Object[] {l.id(), l.code(), l.aisle(), l.bay(), l.level(),
                        l.x(), l.y()}).toList());

        jdbc.batchUpdate("insert into stock(id, product_id, location_id, quantity) values (?, ?, ?, ?)",
                data.stocks().stream().map(s -> new Object[] {s.id(), s.productId(), s.locationId(), s.quantity()})
                        .toList());

        jdbc.batchUpdate("""
                insert into stock_movement(product_id, location_id, delta, reason, reference_id, created_by, created_at)
                values (?, ?, ?, 'INBOUND', 'SEED', ?, ?)
                """, data.stocks().stream().filter(s -> s.quantity() > 0).map(s -> new Object[] {s.productId(),
                s.locationId(), s.quantity(), SYSTEM_USER, inboundAt}).toList());

        jdbc.batchUpdate("""
                insert into vehicle(id, plate, type, max_weight_kg, max_volume_m3, status) values (?, ?, ?, ?, ?, ?)
                """, data.vehicles().stream().map(v -> new Object[] {v.id(), v.plate(), v.type().name(),
                v.maxWeightKg(), v.maxVolumeM3(), v.status().name()}).toList());

        jdbc.batchUpdate("""
                insert into customer(id, name, address, city, district, lat, lon) values (?, ?, ?, ?, ?, ?, ?)
                """, data.customers().stream().map(c -> new Object[] {c.id(), c.name(), c.address(), c.city(),
                c.district(), c.lat(), c.lon()}).toList());

        jdbc.batchUpdate("""
                insert into customer_order(id, order_no, customer_id, status, priority, due_date, note, created_at)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, data.orders().stream().map(o -> new Object[] {o.id(), o.orderNo(), o.customerId(),
                o.status().name(), o.priority().name(), o.dueDate(), o.note(), o.createdAt()}).toList());

        List<Object[]> lines = new ArrayList<>();
        long lineId = 1;
        for (OrderSeed order : data.orders()) {
            for (LineSeed line : order.lines()) {
                lines.add(new Object[] {lineId++, order.id(), line.productId(), line.quantity()});
            }
        }
        jdbc.batchUpdate("insert into order_line(id, order_id, product_id, quantity) values (?, ?, ?, ?)", lines);

        int users = 0;
        if (demoUserPassword != null && !demoUserPassword.isBlank()) {
            jdbc.batchUpdate("""
                    insert into app_user(username, password_hash, full_name, role, customer_id, active)
                    values (?, ?, ?, ?, ?, true)
                    """, data.users().stream().map(u -> new Object[] {u.username(),
                    passwordEncoder.encode(demoUserPassword), u.fullName(), u.role().name(), u.customerId()})
                    .toList());
            users = data.users().size();
        }

        for (String table : SEEDED_TABLES) {
            jdbc.execute("select setval(pg_get_serial_sequence('%1$s', 'id'), coalesce(max(id), 0) + 1, false) from %1$s"
                    .formatted(table));
        }
        jdbc.execute("""
                select setval('customer_order_no_seq',
                    coalesce(max(cast(substring(order_no from 4) as bigint)), 10000)) from customer_order
                """);
        return users;
    }
}
