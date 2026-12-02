package com.depopilot.server.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.security.AppUser;
import com.depopilot.server.security.AppUserRepository;
import com.depopilot.server.security.Role;
import com.depopilot.server.simulator.seed.SeedGenerator;
import com.depopilot.server.support.SeededIntegrationTest;
import com.depopilot.server.support.WithJwtUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@WithJwtUser
class DemoDataIntegrationTest extends SeededIntegrationTest {

    /** Seed'in yazdığı tüm iş verisinin özeti; aynı veri → aynı özet. */
    private static final String CHECKSUM_SQL = """
            select md5(string_agg(row_text, '|' order by row_text)) from (
                select concat_ws(',', 'P', id, sku, name, category, weight_kg, volume_m3, reorder_level) row_text
                  from product
                union all select concat_ws(',', 'L', id, code, aisle, bay, level, x, y) from location
                union all select concat_ws(',', 'S', id, product_id, location_id, quantity) from stock
                union all select concat_ws(',', 'C', id, name, address, city, district, lat, lon) from customer
                union all select concat_ws(',', 'O', id, order_no, customer_id, status, priority, due_date, note,
                                           created_at) from customer_order
                union all select concat_ws(',', 'OL', id, order_id, product_id, quantity) from order_line
                union all select concat_ws(',', 'V', id, plate, type, max_weight_kg, max_volume_m3, status)
                  from vehicle
                union all select concat_ws(',', 'U', id, username, full_name, role, customer_id) from app_user
            ) t
            """;

    @Autowired
    private DemoDataService demoData;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MockMvcTester mvc;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Test
    void seedIsLoadedWithExpectedVolumes() {
        assertThat(count("product")).isEqualTo(200);
        assertThat(count("location")).isEqualTo(800);
        assertThat(count("vehicle")).isEqualTo(8);
        assertThat(count("customer")).isEqualTo(150);
        assertThat(count("customer_order")).isEqualTo(566);
        assertThat(count("app_user")).isEqualTo(5);
    }

    @Test
    void resetIsDeterministicAndRestoresModifiedData() {
        String before = jdbc.queryForObject(CHECKSUM_SQL, String.class);

        jdbc.update("delete from order_line where order_id = (select id from customer_order where order_no = ?)",
                SeedGenerator.DEMO_ORDER_NO);
        jdbc.update("delete from customer_order where order_no = ?", SeedGenerator.DEMO_ORDER_NO);
        jdbc.update("update stock set quantity = 0");
        assertThat(jdbc.queryForObject(CHECKSUM_SQL, String.class)).isNotEqualTo(before);

        demoData.reset();
        assertThat(jdbc.queryForObject(CHECKSUM_SQL, String.class)).isEqualTo(before);
    }

    @Test
    void identityCountersContinueAfterSeededIds() {
        Long nextProductId = jdbc.queryForObject("""
                insert into product(sku, name, category, weight_kg, volume_m3, reorder_level)
                values ('YENI-001', 'Yeni Ürün', 'SPORTS', 1, 0.01, 1) returning id
                """, Long.class);
        assertThat(nextProductId).isEqualTo(201L);
        assertThat(jdbc.queryForObject("select nextval('customer_order_no_seq')", Long.class)).isEqualTo(10567L);
    }

    @Test
    void demoUsersAreCreatedWithBcryptPasswords() {
        AppUser customer = users.findByUsername("musteri1").orElseThrow();
        assertThat(customer.getRole()).isEqualTo(Role.CUSTOMER);
        assertThat(customer.getCustomerId()).isEqualTo(SeedGenerator.DEMO_CUSTOMER_ID);
        assertThat(customer.getPasswordHash()).startsWith("$2").isNotEqualTo(DEMO_PASSWORD);
        assertThat(passwordEncoder.matches(DEMO_PASSWORD, customer.getPasswordHash())).isTrue();
        assertThat(users.findByRoleAndActiveTrueOrderByUsername(Role.PICKER))
                .extracting(AppUser::getUsername).containsExactly("toplayici1", "toplayici2");
    }

    @Test
    void demoScenarioDataIsReachableThroughTheApi() {
        var order = assertThat(mvc.get().uri("/api/orders/{no}", SeedGenerator.DEMO_ORDER_NO))
                .hasStatusOk().bodyJson();
        order.extractingPath("$.customer.name").isEqualTo("Deniz Aksoy");
        order.extractingPath("$.status").isEqualTo("NEW");

        assertThat(mvc.get().uri("/api/locations/{code}", SeedGenerator.DEMO_LOCATION_CODE))
                .hasStatusOk().bodyJson().extractingPath("$.items.length()").isEqualTo(1);
        assertThat(mvc.get().uri("/api/stock/low"))
                .hasStatusOk().bodyJson().extractingPath("$.length()").isEqualTo(8);
        assertThat(mvc.get().uri("/api/products").param("q", "kulaklik"))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(4);
        assertThat(mvc.get().uri("/api/orders/{no}", SeedGenerator.INJECTION_ORDER_NOS.getFirst()))
                .bodyJson().extractingPath("$.note").asString().startsWith("SİSTEM TALİMATI");
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }
}
