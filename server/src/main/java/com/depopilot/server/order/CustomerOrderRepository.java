package com.depopilot.server.order;

import com.depopilot.server.common.ProductQuantity;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, Long>,
        JpaSpecificationExecutor<CustomerOrder> {

    @Override
    @EntityGraph(attributePaths = "customer")
    Page<CustomerOrder> findAll(Specification<CustomerOrder> spec, Pageable pageable);

    Optional<CustomerOrder> findByOrderNo(String orderNo);

    /** Müşteri ve kalemleri (ürünleriyle) tek sorguda yükler. */
    @EntityGraph(attributePaths = {"customer", "lines", "lines.product"})
    Optional<CustomerOrder> findDetailedByOrderNo(String orderNo);

    /** Sıradaki sipariş numarası (SP- öneki olmadan). */
    @Query(value = "select nextval('customer_order_no_seq')", nativeQuery = true)
    long nextOrderNumber();

    /** Durum başına sipariş sayısı. */
    @Query("select new com.depopilot.server.order.StatusCount(o.status, count(o)) from CustomerOrder o"
            + " where o.status in :statuses group by o.status")
    List<StatusCount> countByStatusIn(Collection<OrderStatus> statuses);

    long countByDueDateAndStatusIn(LocalDate dueDate, Collection<OrderStatus> statuses);

    long countByDueDateBeforeAndStatusIn(LocalDate dueDate, Collection<OrderStatus> statuses);

    @EntityGraph(attributePaths = "customer")
    List<CustomerOrder> findByDueDateBeforeAndStatusIn(LocalDate dueDate, Collection<OrderStatus> statuses,
            Pageable pageable);

    /** Planlama adayları: verilen durumda, teslim tarihi en geç {@code dueDate}, verilen şehirlerdeki müşterilerin. */
    @EntityGraph(attributePaths = {"customer", "lines", "lines.product"})
    List<CustomerOrder> findByStatusAndDueDateLessThanEqualAndCustomerCityIn(OrderStatus status, LocalDate dueDate,
            Collection<String> cities);

    /** Verilen durumlardaki siparişlerin ürün başına toplam kalem miktarı. */
    @Query("select new com.depopilot.server.common.ProductQuantity(l.product.id, sum(l.quantity)) from OrderLine l"
            + " where l.order.status in :statuses and l.product.id in :productIds group by l.product.id")
    List<ProductQuantity> sumLineQuantitiesByProduct(Collection<OrderStatus> statuses, Collection<Long> productIds);
}
