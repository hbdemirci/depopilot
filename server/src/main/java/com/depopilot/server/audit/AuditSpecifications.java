package com.depopilot.server.audit;

import com.depopilot.server.common.TextSearch;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

final class AuditSpecifications {

    private AuditSpecifications() {
    }

    static Specification<AuditLog> matching(AuditFilter filter) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (TextSearch.hasText(filter.username())) {
                predicates.add(cb.equal(root.get("username"), filter.username().trim()));
            }
            if (filter.channel() != null) {
                predicates.add(cb.equal(root.get("channel"), filter.channel()));
            }
            if (TextSearch.hasText(filter.action())) {
                predicates.add(cb.equal(root.get("action"), filter.action().trim()));
            }
            if (filter.success() != null) {
                predicates.add(cb.equal(root.get("success"), filter.success()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
