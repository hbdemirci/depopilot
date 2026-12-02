package com.depopilot.server.order;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, Long>,
        JpaSpecificationExecutor<CustomerOrder> {

    @Override
    @EntityGraph(attributePaths = "customer")
    Page<CustomerOrder> findAll(Specification<CustomerOrder> spec, Pageable pageable);

    Optional<CustomerOrder> findByOrderNo(String orderNo);

    /** Müşteri ve kalemleri (ürünleriyle) tek sorguda yükler. */
    @EntityGraph(attributePaths = {"customer", "lines", "lines.product"})
    Optional<CustomerOrder> findDetailedByOrderNo(String orderNo);
}
