package com.depopilot.server.order;

import com.depopilot.server.common.TextSearch;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Sipariş arama filtresi; null alanlar filtre uygulamaz. */
public record OrderFilter(OrderStatus status, OrderPriority priority, String city, String district,
        LocalDate dueDate, Long customerId, String orderNo) {

    public static OrderFilter none() {
        return new OrderFilter(null, null, null, null, null, null, null);
    }

    Specification<CustomerOrder> toSpecification() {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (priority != null) {
                predicates.add(cb.equal(root.get("priority"), priority));
            }
            if (dueDate != null) {
                predicates.add(cb.equal(root.get("dueDate"), dueDate));
            }
            if (TextSearch.hasText(orderNo)) {
                predicates.add(cb.like(root.get("orderNo"),
                        "%" + orderNo.trim().toUpperCase(Locale.ROOT) + "%"));
            }
            if (customerId != null || TextSearch.hasText(city) || TextSearch.hasText(district)) {
                Join<Object, Object> customer = root.join("customer");
                if (customerId != null) {
                    predicates.add(cb.equal(customer.get("id"), customerId));
                }
                if (TextSearch.hasText(city)) {
                    predicates.add(cb.equal(TextSearch.folded(cb, customer.get("city")), TextSearch.fold(city)));
                }
                if (TextSearch.hasText(district)) {
                    predicates.add(cb.equal(TextSearch.folded(cb, customer.get("district")),
                            TextSearch.fold(district)));
                }
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
