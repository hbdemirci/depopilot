package com.depopilot.server.picking;

import com.depopilot.server.common.ProductQuantity;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PickTaskRepository extends JpaRepository<PickTask, Long> {

    /** Ürün başına verilen durumdaki görevlerin toplam miktarı. */
    @Query("select new com.depopilot.server.common.ProductQuantity(l.product.id, sum(t.quantity)) from PickTask t"
            + " join t.orderLine l where t.status = :status and l.product.id in :productIds group by l.product.id")
    List<ProductQuantity> sumByProduct(PickTaskStatus status, Collection<Long> productIds);

    /** Ürün ve lokasyon başına verilen durumdaki görevlerin toplam miktarı. */
    @Query("select new com.depopilot.server.picking.LocationQuantity(l.product.id, t.location.id, sum(t.quantity))"
            + " from PickTask t join t.orderLine l where t.status = :status and l.product.id in :productIds"
            + " group by l.product.id, t.location.id")
    List<LocationQuantity> sumByProductAndLocation(PickTaskStatus status, Collection<Long> productIds);

    /** Görevin siparişi; görev bu toplayıcıya atanmış değilse boş (başkasının görevi "bulunamadı" olur). */
    @Query("select t.orderLine.order.id from PickTask t where t.id = :taskId and t.pickList.picker.username = :username")
    Optional<Long> findOrderIdForPicker(long taskId, String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PickTask t where t.id = :id")
    Optional<PickTask> findForUpdateById(long id);

    /** Siparişin görevlerini kimlik sırasıyla kilitler (sipariş iptalinde). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PickTask t where t.orderLine.order.id = :orderId order by t.id")
    List<PickTask> findForUpdateByOrderId(long orderId);

    /** Siparişin görevleri (durumdan bağımsız). */
    @Query("select t from PickTask t where t.orderLine.order.id = :orderId order by t.id")
    List<PickTask> findByOrderId(long orderId);

    /** Toplayıcının bekleyen görevleri: önce liste, liste içinde optimize edilmiş sıra. */
    @EntityGraph(attributePaths = {"pickList", "location", "orderLine", "orderLine.product", "orderLine.order"})
    @Query("select t from PickTask t where t.pickList.picker.username = :username"
            + " and t.status = com.depopilot.server.picking.PickTaskStatus.TODO"
            + " order by t.pickList.id, t.sequence")
    List<PickTask> findTodoByPicker(String username, Pageable pageable);

    @Query("select count(t) from PickTask t where t.pickList.picker.username = :username"
            + " and t.status = com.depopilot.server.picking.PickTaskStatus.TODO")
    long countTodoByPicker(String username);
}
