package com.depopilot.server.planning;

import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.planning.PlanViews.PlanSummary;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Sevkiyat planları (salt okuma). Plan önerisi MCP tool'u {@code propose_shipment_plan} ile oluşur. */
@RestController
@RequestMapping("/api/plans")
class PlanController {

    private final PlanningService planning;

    PlanController(PlanningService planning) {
        this.planning = planning;
    }

    /** En yeni plan önce. */
    @GetMapping
    PageResponse<PlanSummary> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) int size) {
        return planning.list(page, size);
    }

    @GetMapping("/{id}")
    PlanDetail get(@PathVariable long id) {
        return planning.get(id);
    }

    /** Harita için GeoJSON (spec 12 / Faz 8). */
    @GetMapping("/{id}/geojson")
    PlanGeoJson.FeatureCollection geoJson(@PathVariable long id) {
        return planning.geoJson(id);
    }
}
