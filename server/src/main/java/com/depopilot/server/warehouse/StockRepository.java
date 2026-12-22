package com.depopilot.server.warehouse;

import com.depopilot.server.common.ProductQuantity;
import jakarta.persistence.LockModeType;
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

public interface StockRepository extends JpaRepository<Stock, Long>, JpaSpecificationExecutor<Stock> {

    @Override
    @EntityGraph(attributePaths = {"product", "location"})
    Page<Stock> findAll(Specification<Stock> spec, Pageable pageable);

    @Query("select s from Stock s join fetch s.location l where s.product.id in :productIds order by l.code")
    List<Stock> findWithLocationByProductIds(Collection<Long> productIds);

    @Query("select s from Stock s join fetch s.product p where s.location.id = :locationId order by p.sku")
    List<Stock> findWithProductByLocationId(Long locationId);

    /** Bir rafın bütün seviyelerindeki dolu stok satırları. */
    @Query("select s from Stock s join fetch s.product p join fetch s.location l"
            + " where l.aisle = :aisle and l.bay = :bay and s.quantity > 0 order by l.code, p.sku")
    List<Stock> findStockedByShelf(String aisle, int bay);

    Optional<Stock> findByProductIdAndLocationId(Long productId, Long locationId);

    /**
     * Ürünlerin tüm raf stoklarını kimlik sırasıyla kilitler. Stoğu değiştiren işlemler (plan onayı,
     * toplama, düzeltme, iade) satırları hep bu sırayla kilitler; eşzamanlı işlemler birbirini bekler, kilitlenmez.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Stock s where s.product.id in :productIds order by s.id")
    List<Stock> findForUpdateByProductIds(Collection<Long> productIds);

    /** Ürün başına tüm lokasyonlardaki toplam eldeki stok. */
    @Query("select new com.depopilot.server.common.ProductQuantity(s.product.id, sum(s.quantity)) from Stock s"
            + " where s.product.id in :productIds group by s.product.id")
    List<ProductQuantity> sumOnHandByProduct(Collection<Long> productIds);

    /** Toplam stoğu yeniden sipariş seviyesinin altında kalan ürünler (hiç stoğu olmayanlar dahil). */
    @Query("""
            select new com.depopilot.server.warehouse.LowStockRow(
                p.sku, p.name, p.category, coalesce(sum(s.quantity), 0L), p.reorderLevel)
            from Product p left join Stock s on s.product = p
            group by p.id, p.sku, p.name, p.category, p.reorderLevel
            having coalesce(sum(s.quantity), 0L) < p.reorderLevel
            order by p.reorderLevel - coalesce(sum(s.quantity), 0L) desc, p.sku
            """)
    List<LowStockRow> findLowStock();
}
