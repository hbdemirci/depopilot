package com.depopilot.server.planning;

import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    /** Onaylı planlardaki tamamlanmamış seferler (teslimat simülasyonu), kimlik sırasıyla. */
    @EntityGraph(attributePaths = {"plan", "vehicle"})
    @Query("select s from Shipment s where s.plan.status = com.depopilot.server.planning.PlanStatus.APPROVED"
            + " and s.status <> com.depopilot.server.planning.ShipmentStatus.COMPLETED order by s.id")
    List<Shipment> findActive();
}
