package com.depopilot.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depopilot.server.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Flyway şemasındaki veritabanı kısıtlarının gerçekten uygulandığını doğrular. */
@Transactional
class SchemaConstraintsTest extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void flywayCreatesAllCoreTables() {
        var tables = jdbc.queryForList("""
                select table_name from information_schema.tables
                where table_schema = 'public' and table_name <> 'flyway_schema_history'
                """, String.class);
        assertThat(tables).contains("product", "location", "stock", "stock_movement", "customer",
                "customer_order", "order_line", "vehicle", "app_user");
    }

    @Test
    void stockQuantityCannotBeNegative() {
        long productId = insertProduct("CHK-001");
        long locationId = insertLocation("A", 1, 1);
        assertThatThrownBy(() -> jdbc.update(
                "insert into stock(product_id, location_id, quantity) values (?, ?, -1)", productId, locationId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void productLocationPairIsUnique() {
        long productId = insertProduct("CHK-002");
        long locationId = insertLocation("A", 2, 1);
        jdbc.update("insert into stock(product_id, location_id, quantity) values (?, ?, 5)", productId, locationId);
        assertThatThrownBy(() -> jdbc.update(
                "insert into stock(product_id, location_id, quantity) values (?, ?, 3)", productId, locationId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void locationAisleMustBeBetweenAandJ() {
        assertThatThrownBy(() -> insertLocation("K", 1, 1)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void customerUserMustBeLinkedToCustomer() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into app_user(username, password_hash, full_name, role, customer_id)
                values ('m1', 'x', 'Müşteri', 'CUSTOMER', null)
                """)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void nonCustomerUserCannotBeLinkedToCustomer() {
        Long customerId = jdbc.queryForObject("""
                insert into customer(name, address, city, district, lat, lon)
                values ('A', 'B', 'İzmir', 'Konak', 38.4, 27.1) returning id
                """, Long.class);
        assertThatThrownBy(() -> jdbc.update("""
                insert into app_user(username, password_hash, full_name, role, customer_id)
                values ('d1', 'x', 'Müdür', 'MANAGER', ?)
                """, customerId)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void orderStatusMustBeKnown() {
        Long customerId = jdbc.queryForObject("""
                insert into customer(name, address, city, district, lat, lon)
                values ('A', 'B', 'İzmir', 'Konak', 38.4, 27.1) returning id
                """, Long.class);
        assertThatThrownBy(() -> jdbc.update("""
                insert into customer_order(order_no, customer_id, status, priority, due_date, created_at)
                values ('SP-1', ?, 'SHIPPED', 'NORMAL', current_date, now())
                """, customerId)).isInstanceOf(DataIntegrityViolationException.class);
    }

    private long insertProduct(String sku) {
        return jdbc.queryForObject("""
                insert into product(sku, name, category, weight_kg, volume_m3, reorder_level)
                values (?, 'Test', 'SPORTS', 1, 0.01, 1) returning id
                """, Long.class, sku);
    }

    private long insertLocation(String aisle, int bay, int level) {
        return jdbc.queryForObject("""
                insert into location(code, aisle, bay, level, x, y) values (?, ?, ?, ?, 0, 0) returning id
                """, Long.class, aisle + "-" + bay + "-" + level, aisle, bay, level);
    }
}
