package com.depopilot.server.planning;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ShipmentPlanRepository extends JpaRepository<ShipmentPlan, Long> {

    /** Plan, seferleri ve araçları; duraklar ve siparişler toplu (batch) yüklenir. */
    @EntityGraph(attributePaths = {"shipments", "shipments.vehicle"})
    Optional<ShipmentPlan> findDetailedById(Long id);

    /** Verilen teslim günü için belirtilen durumdaki planlarda kullanılan araçlar. */
    @Query("select distinct s.vehicle.id from Shipment s where s.plan.deliveryDate = :date"
            + " and s.plan.status in :statuses")
    List<Long> findVehicleIdsUsedOn(LocalDate date, Collection<PlanStatus> statuses);
}
