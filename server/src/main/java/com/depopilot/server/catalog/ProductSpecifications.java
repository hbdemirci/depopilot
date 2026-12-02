package com.depopilot.server.catalog;

import com.depopilot.server.common.TextSearch;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

public final class ProductSpecifications {

    private ProductSpecifications() {
    }

    /**
     * Ürün filtresi. {@code query} SKU veya ürün adında (Türkçe karakter duyarsız) geçen metindir.
     * Boş/null parametreler filtre uygulamaz.
     */
    public static Specification<Product> matching(String query, ProductCategory category) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (TextSearch.hasText(query)) {
                String pattern = TextSearch.containsPattern(query);
                predicates.add(cb.or(
                        cb.like(TextSearch.folded(cb, root.get("sku")), pattern, '\\'),
                        cb.like(TextSearch.folded(cb, root.get("name")), pattern, '\\')));
            }
            if (category != null) {
                predicates.add(cb.equal(root.get("category"), category));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
