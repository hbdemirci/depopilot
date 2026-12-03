package com.depopilot.server.picking;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PickListRepository extends JpaRepository<PickList, Long> {

    /** Toplayıcı başına bitmemiş liste sayısı (yük dengeli atama için). */
    @Query("select new com.depopilot.server.picking.PickerLoad(l.picker.id, count(l)) from PickList l"
            + " where l.status <> com.depopilot.server.picking.PickListStatus.DONE group by l.picker.id")
    List<PickerLoad> countOpenByPicker();

    /** Toplayıcının verilen durumlardaki listeleri, oluşturulma sırasıyla. */
    @EntityGraph(attributePaths = {"shipment", "shipment.vehicle", "shipment.plan"})
    @Query("select l from PickList l where l.picker.username = :username and l.status in :statuses order by l.id")
    List<PickList> findByPicker(String username, Collection<PickListStatus> statuses);

    /** Planın toplama listeleri, sefer sırasıyla. */
    @EntityGraph(attributePaths = {"shipment", "shipment.vehicle", "picker"})
    @Query("select l from PickList l where l.shipment.plan.id = :planId order by l.shipment.id")
    List<PickList> findByPlanId(long planId);
}
