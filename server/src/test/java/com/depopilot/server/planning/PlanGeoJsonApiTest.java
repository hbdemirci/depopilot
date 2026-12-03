package com.depopilot.server.planning;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.approval.Requester;
import com.depopilot.server.audit.AuditChannel;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.planning.PlanViews.ShipmentView;
import com.depopilot.server.security.Role;
import com.depopilot.server.simulator.DemoDataService;
import com.depopilot.server.simulator.SimulationClock;
import com.depopilot.server.support.SeededIntegrationTest;
import com.depopilot.server.support.WithJwtUser;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

/** {@code GET /api/plans/{id}/geojson}: depo, her sefer için depodan çıkıp dönen çizgi ve numaralı duraklar. */
@WithJwtUser(Role.DISPATCHER)
class PlanGeoJsonApiTest extends SeededIntegrationTest {

    @Autowired
    private DemoDataService demoData;

    @Autowired
    private SimulationClock clock;

    @Autowired
    private PlanningService planning;

    @Autowired
    private OptimizationProperties properties;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JsonMapper json;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Test
    @SuppressWarnings("unchecked")
    void geoJsonHasTheDepotEveryRouteAndNumberedStops() {
        PlanDetail plan = planning.propose(new ProposePlanCommand(List.of("Aydın"), clock.today().plusDays(1), null),
                new Requester("sevkiyat", Role.DISPATCHER, AuditChannel.MCP)).plan();

        MvcTestResult result = mvc.get().uri("/api/plans/{id}/geojson", plan.id()).exchange();
        assertThat(result).hasStatusOk();
        Map<String, Object> body = json.readValue(result.getResponse().getContentAsByteArray(), Map.class);
        assertThat(body).containsEntry("type", "FeatureCollection").containsEntry("planId", plan.id().intValue());
        List<Map<String, Object>> features = (List<Map<String, Object>>) body.get("features");
        int stopCount = plan.shipments().stream().mapToInt(ShipmentView::stopCount).sum();
        assertThat(features).hasSize(1 + plan.shipments().size() + stopCount);

        List<Double> depot = List.of(properties.depotLocation().lon(), properties.depotLocation().lat());
        assertThat(geometry(features.get(0))).containsEntry("type", "Point").containsEntry("coordinates", depot);
        assertThat(props(features.get(0))).containsEntry("kind", "DEPOT");

        ShipmentView first = plan.shipments().get(0);
        Map<String, Object> route = features.get(1);
        assertThat(props(route)).containsEntry("kind", "ROUTE").containsEntry("vehicleIndex", 0)
                .containsEntry("plate", first.vehicle().plate()).containsEntry("stopCount", first.stopCount());
        List<List<Double>> line = (List<List<Double>>) geometry(route).get("coordinates");
        // Koordinatlar [boylam, enlem]; çizgi depodan çıkar, durakları sırayla dolaşır, depoya döner.
        assertThat(line).hasSize(first.stopCount() + 2).first().isEqualTo(depot);
        assertThat(line).last().isEqualTo(depot);
        assertThat(line.get(1)).containsExactly(first.stops().get(0).lon(), first.stops().get(0).lat());

        Map<String, Object> stop = features.get(2);
        assertThat(props(stop)).containsEntry("kind", "STOP").containsEntry("sequence", 1)
                .containsEntry("customerName", first.stops().get(0).customerName())
                .containsEntry("orderNos",
                        first.stops().get(0).orders().stream().map(PlanViews.OrderRef::orderNo).toList());
        assertThat(features).filteredOn(f -> "ROUTE".equals(props(f).get("kind")))
                .extracting(f -> props(f).get("vehicleIndex"))
                .containsExactlyElementsOf(IntStream.range(0, plan.shipments().size()).boxed().toList());
    }

    @Test
    void unknownPlanIsNotFound() {
        assertThat(mvc.get().uri("/api/plans/{id}/geojson", 999_999)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> geometry(Map<String, Object> feature) {
        return (Map<String, Object>) feature.get("geometry");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> props(Map<String, Object> feature) {
        return (Map<String, Object>) feature.get("properties");
    }
}
