package com.depopilot.server.warehouse;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.catalog.ProductCategory;
import com.depopilot.server.common.TextSearch;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

final class StockSpecifications {

    private StockSpecifications() {
    }

    static Specification<Stock> matching(String query, String locationCode, String aisle, ProductCategory category) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            Join<Stock, Product> product = root.join("product");
            Join<Stock, Location> location = root.join("location");
            if (TextSearch.hasText(query)) {
                String pattern = TextSearch.containsPattern(query);
                predicates.add(cb.or(
                        cb.like(TextSearch.folded(cb, product.get("sku")), pattern, '\\'),
                        cb.like(TextSearch.folded(cb, product.get("name")), pattern, '\\')));
            }
            if (TextSearch.hasText(locationCode)) {
                predicates.add(cb.equal(location.get("code"), locationCode.trim().toUpperCase(Locale.ROOT)));
            }
            if (TextSearch.hasText(aisle)) {
                predicates.add(cb.equal(location.get("aisle"), aisle.trim().toUpperCase(Locale.ROOT)));
            }
            if (category != null) {
                predicates.add(cb.equal(product.get("category"), category));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
