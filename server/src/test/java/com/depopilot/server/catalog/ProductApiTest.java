package com.depopilot.server.catalog;

import static org.assertj.core.api.Assertions.assertThat;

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
class ProductApiTest extends IntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestData data;

    @BeforeEach
    void setUp() {
        data.product("ELK-9001", "Kablosuz Kulaklık", ProductCategory.ELECTRONICS, 10);
        data.product("ELK-9002", "Kablolu Kulaklık", ProductCategory.ELECTRONICS, 10);
        data.product("SPR-9001", "Yoga Matı", ProductCategory.SPORTS, 5);
        data.product("KOZ-9001", "Şampuan 400 ml", ProductCategory.COSMETICS, 5);
    }

    @Test
    void searchIsTurkishCharacterInsensitive() {
        for (String query : new String[] {"kulaklık", "KULAKLIK", "kulaklik"}) {
            assertThat(mvc.get().uri("/api/products").param("q", query))
                    .hasStatusOk()
                    .bodyJson()
                    .extractingPath("$.items[*].sku")
                    .asArray()
                    .containsExactly("ELK-9001", "ELK-9002");
        }
        assertThat(mvc.get().uri("/api/products").param("q", "sampuan"))
                .bodyJson().extractingPath("$.items[0].sku").isEqualTo("KOZ-9001");
    }

    @Test
    void searchMatchesSkuAndFiltersByCategory() {
        assertThat(mvc.get().uri("/api/products").param("q", "spr-90"))
                .bodyJson().extractingPath("$.items[*].sku").asArray().containsExactly("SPR-9001");
        assertThat(mvc.get().uri("/api/products").param("q", "9001").param("category", "SPORTS"))
                .bodyJson().extractingPath("$.items[*].sku").asArray().containsExactly("SPR-9001");
    }

    @Test
    void searchIsPaginated() {
        var json = assertThat(mvc.get().uri("/api/products").param("q", "kulak").param("size", "1"))
                .hasStatusOk().bodyJson();
        json.extractingPath("$.items.length()").isEqualTo(1);
        json.extractingPath("$.totalItems").isEqualTo(2);
        json.extractingPath("$.hasMore").isEqualTo(true);
    }

    @Test
    void getBySkuReturnsTurkishCategoryLabel() {
        assertThat(mvc.get().uri("/api/products/KOZ-9001"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.categoryLabel").isEqualTo("Kozmetik");
    }

    @Test
    void unknownSkuReturns404WithTurkishMessage() {
        assertThat(mvc.get().uri("/api/products/YOK-0000"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Ürün bulunamadı: YOK-0000");
    }

    @Test
    void invalidCategoryReturns400() {
        assertThat(mvc.get().uri("/api/products").param("category", "FOOD"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.detail").asString().contains("category=FOOD");
    }
}
