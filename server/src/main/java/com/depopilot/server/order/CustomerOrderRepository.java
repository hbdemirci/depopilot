package com.depopilot.server.order;

import jakarta.persistence.LockModeType;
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
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, Long>,
        JpaSpecificationExecutor<CustomerOrder> {

    @Override
    @EntityGraph(attributePaths = "customer")
    Page<CustomerOrder> findAll(Specification<CustomerOrder> spec, Pageable pageable);

    Optional<CustomerOrder> findByOrderNo(String orderNo);

    /** Siparişi değiştirmeden önce kilitler (iptal, toplama). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id = :id")
    Optional<CustomerOrder> findForUpdateById(long id);

    /** Siparişleri kimlik sırasıyla kilitler (plan onayı). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id in :ids order by o.id")
    List<CustomerOrder> findForUpdateByIdIn(Collection<Long> ids);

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
}
