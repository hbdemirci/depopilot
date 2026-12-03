package com.depopilot.server.planning;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ShipmentPlanRepository extends JpaRepository<ShipmentPlan, Long> {

    /** Plan, seferleri ve araçları; duraklar ve siparişler toplu (batch) yüklenir. */
    @EntityGraph(attributePaths = {"shipments", "shipments.vehicle"})
    Optional<ShipmentPlan> findDetailedById(Long id);

    /** Onay için planı kilitler; aynı planı eşzamanlı iki karar değiştiremez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ShipmentPlan p where p.id = :id")
    Optional<ShipmentPlan> findForUpdateById(long id);

    /** Plandaki siparişlerin kimlikleri (siparişleri yüklemeden, önce kilitlemek için). */
    @Query("select distinct o.id from ShipmentPlan p join p.shipments s join s.stops st join st.orders o"
            + " where p.id = :planId")
    List<Long> findOrderIds(long planId);

    /** Plandaki araçların kimlikleri. */
    @Query("select distinct s.vehicle.id from Shipment s where s.plan.id = :planId")
    List<Long> findVehicleIds(long planId);

    /** Verilen teslim günü için belirtilen durumdaki planlarda kullanılan araçlar. */
    @Query("select distinct s.vehicle.id from Shipment s where s.plan.deliveryDate = :date"
            + " and s.plan.status in :statuses")
    List<Long> findVehicleIdsUsedOn(LocalDate date, Collection<PlanStatus> statuses);
}
