package com.depopilot.server.warehouse;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.catalog.ProductCategory;
import com.depopilot.server.support.IntegrationTest;
import com.depopilot.server.support.TestData;
import com.depopilot.server.support.WithJwtUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@WithJwtUser
class WarehouseApiTest extends IntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestData data;

    @BeforeEach
    void setUp() {
        Product headphones = data.product("WTS-0001", "Bluetooth Kulaklık", ProductCategory.ELECTRONICS, 10);
        Product mat = data.product("WTS-0002", "Pilates Matı", ProductCategory.SPORTS, 3);
        Product pen = data.product("WTS-0003", "Jel Kalem", ProductCategory.STATIONERY, 50);
        data.product("WTS-0004", "Hiç Stoğu Olmayan Ürün", ProductCategory.HOME_LIVING, 2);

        Location b07 = data.location("B", 7, 2);
        Location c11 = data.location("C", 11, 1);
        data.stock(headphones, b07, 4);
        data.stock(headphones, c11, 2);
        data.stock(mat, b07, 8);
        data.stock(pen, c11, 45);
    }

    @Test
    void locationDetailListsItsContents() {
        var json = assertThat(mvc.get().uri("/api/locations/b-07-2")).hasStatusOk().bodyJson();
        json.extractingPath("$.location.code").isEqualTo("B-07-2");
        json.extractingPath("$.items[*].sku").asArray().containsExactly("WTS-0001", "WTS-0002");
        json.extractingPath("$.items[0].quantity").isEqualTo(4);
    }

    @Test
    void locationsCanBeFilteredByAisle() {
        assertThat(mvc.get().uri("/api/locations").param("aisle", "c"))
                .bodyJson().extractingPath("$.items[*].code").asArray().containsExactly("C-11-1");
    }

    @Test
    void unknownLocationReturns404() {
        assertThat(mvc.get().uri("/api/locations/Z-99-9"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.detail").isEqualTo("Lokasyon bulunamadı: Z-99-9");
    }

    @Test
    void stockEntriesCanBeFilteredByLocationAndQuery() {
        assertThat(mvc.get().uri("/api/stock").param("locationCode", "C-11-1"))
                .bodyJson().extractingPath("$.items[*].sku").asArray().containsExactly("WTS-0001", "WTS-0003");
        assertThat(mvc.get().uri("/api/stock").param("q", "kulaklik"))
                .bodyJson().extractingPath("$.items[*].locationCode").asArray().containsExactly("B-07-2", "C-11-1");
    }

    @Test
    void productStockShowsTotalsAndLocations() {
        var json = assertThat(mvc.get().uri("/api/stock/products/WTS-0001")).hasStatusOk().bodyJson();
        json.extractingPath("$.totalQuantity").isEqualTo(6);
        json.extractingPath("$.belowReorderLevel").isEqualTo(true);
        json.extractingPath("$.locations[*].locationCode").asArray().containsExactly("B-07-2", "C-11-1");
    }

    @Test
    void lowStockListsProductsBelowReorderLevelOrderedByShortage() {
        // WTS-0001: 6/10 (eksik 4), WTS-0003: 45/50 (eksik 5), WTS-0004: 0/2 (eksik 2); WTS-0002 yeterli
        var json = assertThat(mvc.get().uri("/api/stock/low")).hasStatusOk().bodyJson();
        json.extractingPath("$[?(@.sku =~ /WTS-.*/)].sku").asArray()
                .containsExactly("WTS-0003", "WTS-0001", "WTS-0004");
        json.extractingPath("$[?(@.sku == 'WTS-0004')].shortage").asArray().containsExactly(2);
    }
}
