package com.depopilot.server.planning;

import com.depopilot.server.planning.PlanViews.PlanDetail;
import java.time.LocalDate;
import java.util.List;

/**
 * Plan önerisinin sonucu. Planlanabilir sipariş yoksa plan kaydedilmez ve {@code plan} {@code null}'dır.
 *
 * @param candidateOrders         şehir/tarih/durum filtresine uyan sipariş sayısı
 * @param insufficientStockOrders bunlardan stoğu yetmediği için plana alınmayanlar
 */
public record PlanProposal(PlanDetail plan, List<String> cities, LocalDate deliveryDate, int candidateOrders,
        int insufficientStockOrders) {

    public boolean created() {
        return plan != null;
    }
}
