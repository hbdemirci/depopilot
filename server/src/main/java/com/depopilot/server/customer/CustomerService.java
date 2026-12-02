package com.depopilot.server.customer;

import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.common.TextSearch;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CustomerService {

    private final CustomerRepository customers;

    public CustomerService(CustomerRepository customers) {
        this.customers = customers;
    }

    public PageResponse<CustomerView> search(String query, String city, String district, int page, int size) {
        var result = customers.findAll(matching(query, city, district),
                Paging.of(page, size, Sort.by("city", "district", "name")));
        return PageResponse.of(result, CustomerView::from);
    }

    public CustomerView get(long id) {
        return customers.findById(id)
                .map(CustomerView::from)
                .orElseThrow(() -> new NotFoundException("Müşteri bulunamadı: " + id));
    }

    private static Specification<Customer> matching(String query, String city, String district) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (TextSearch.hasText(query)) {
                predicates.add(cb.like(TextSearch.folded(cb, root.get("name")), TextSearch.containsPattern(query),
                        '\\'));
            }
            if (TextSearch.hasText(city)) {
                predicates.add(cb.equal(TextSearch.folded(cb, root.get("city")), TextSearch.fold(city)));
            }
            if (TextSearch.hasText(district)) {
                predicates.add(cb.equal(TextSearch.folded(cb, root.get("district")), TextSearch.fold(district)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
