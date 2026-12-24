package com.depopilot.server.optimization.routing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.depopilot.server.optimization.geo.DistanceCalculator;
import com.depopilot.server.optimization.geo.GeoPoint;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ShipmentPlannerTest {

    private static final GeoPoint DEPOT = new GeoPoint(38.43, 27.42);
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 1, 9, 0);
    /** Küçük örneklerde çözüm sayısı sınırı deterministik durmayı sağlar; süre sınırı yalnızca güvenlik içindir. */
    private static final RoutingSettings SETTINGS = RoutingSettings.DEFAULTS
            .withSearchLimits(Duration.ofSeconds(30), 300);

    private final ShipmentPlanner planner = new ShipmentPlanner(SETTINGS);
    private final DistanceCalculator distances = new DistanceCalculator(SETTINGS.roadFactor());

    // ------------------------------------------------------------------ bilinen küçük örnekler

    @ParameterizedTest
    @EnumSource(PlanningMethod.class)
    void ordersOfTheSameCustomerShareOneStop(PlanningMethod method) {
        GeoPoint home = new GeoPoint(38.46, 27.11);
        var problem = new RoutingProblem(DEPOT, List.of(
                order(1, 7, home, 10, 0.1, 0),
                order(2, 8, new GeoPoint(38.47, 27.22), 10, 0.1, 1),
                order(3, 7, home, 5, 0.05, 2)), List.of(vehicle(1, 1200, 10)));

        RoutingPlan plan = solve(method, problem);

        assertThat(plan.routes()).hasSize(1);
        List<RouteStop> stops = plan.routes().getFirst().stops();
        assertThat(stops).hasSize(2);
        RouteStop customer7 = stops.stream().filter(s -> s.customerId() == 7).findFirst().orElseThrow();
        assertThat(customer7.orderIds()).containsExactly(1L, 3L);
        assertThat(customer7.weightKg()).isEqualTo(15.0);
        assertThat(stops).extracting(RouteStop::sequence).containsExactly(1, 2);
    }

    @ParameterizedTest
    @EnumSource(PlanningMethod.class)
    void stopsOnOneMeridianAreVisitedInOrder(PlanningMethod method) {
        GeoPoint depot = new GeoPoint(38.0, 27.0);
        var problem = new RoutingProblem(depot, List.of(
                order(1, 3, new GeoPoint(38.2, 27.0), 1, 0.01, 0),
                order(2, 1, new GeoPoint(38.3, 27.0), 1, 0.01, 1),
                order(3, 2, new GeoPoint(38.1, 27.0), 1, 0.01, 2)), List.of(vehicle(1, 1200, 10)));

        VehicleRoute route = solve(method, problem).routes().getFirst();

        List<Long> customers = route.stops().stream().map(RouteStop::customerId).toList();
        assertThat(customers).isIn(List.of(2L, 3L, 1L), List.of(1L, 3L, 2L));
        long farthest = distances.roadMeters(depot, new GeoPoint(38.3, 27.0));
        assertThat(route.distanceM()).isCloseTo(2 * farthest, within(4L));
    }

    @ParameterizedTest
    @EnumSource(PlanningMethod.class)
    void capacityForcesASecondVehicle(PlanningMethod method) {
        var problem = new RoutingProblem(DEPOT, List.of(
                order(1, 1, new GeoPoint(38.41, 27.10), 600, 1, 0),
                order(2, 2, new GeoPoint(38.42, 27.12), 600, 1, 1),
                order(3, 3, new GeoPoint(38.44, 27.14), 600, 1, 2),
                order(4, 4, new GeoPoint(38.45, 27.16), 600, 1, 3)),
                List.of(vehicle(1, 1200, 10), vehicle(2, 1200, 10), vehicle(3, 1200, 10)));

        RoutingPlan plan = solve(method, problem);

        assertThat(plan.metrics().vehicleCount()).isEqualTo(2);
        assertThat(plan.droppedOrderIds()).isEmpty();
        assertThat(plan.routes()).allSatisfy(r -> {
            assertThat(r.stops()).hasSize(2);
            assertThat(r.weightKg()).isEqualTo(1200.0);
            assertThat(r.weightUtilization()).isEqualTo(1.0);
        });
        assertThat(plan.metrics().avgWeightUtilization()).isEqualTo(1.0);
        assertThat(plan.metrics().avgVolumeUtilization()).isEqualTo(0.2);
    }

    @ParameterizedTest
    @EnumSource(PlanningMethod.class)
    void stopThatFitsNoVehicleIsDropped(PlanningMethod method) {
        var problem = new RoutingProblem(DEPOT, List.of(
                order(1, 1, new GeoPoint(38.41, 27.10), 50, 0.5, 0),
                order(2, 2, new GeoPoint(38.42, 27.12), 2000, 1, 1),
                order(3, 3, new GeoPoint(38.44, 27.14), 50, 12, 2)),
                List.of(vehicle(1, 1200, 10), vehicle(2, 1200, 10)));

        RoutingPlan plan = solve(method, problem);

        assertThat(plan.droppedOrderIds()).containsExactly(2L, 3L);
        assertThat(plan.metrics().droppedOrderCount()).isEqualTo(2);
        assertThat(plan.routes()).hasSize(1);
        assertThat(plan.routes().getFirst().stops()).extracting(RouteStop::customerId).containsExactly(1L);
    }

    @ParameterizedTest
    @EnumSource(PlanningMethod.class)
    void maxStopsPerRouteIsRespected(PlanningMethod method) {
        List<DeliveryOrder> orders = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            orders.add(order(i, i, new GeoPoint(38.40 + i * 0.01, 27.15), 10, 0.1, i));
        }
        var problem = new RoutingProblem(DEPOT, orders,
                List.of(vehicle(1, 8000, 40), vehicle(2, 8000, 40), vehicle(3, 8000, 40)));
        var planner = new ShipmentPlanner(SETTINGS.withMaxStopsPerRoute(2));

        RoutingPlan plan = method == PlanningMethod.BASELINE ? planner.baseline(problem) : planner.optimize(problem);

        assertThat(plan.droppedOrderIds()).isEmpty();
        assertThat(plan.metrics().vehicleCount()).isEqualTo(3);
        assertThat(plan.routes()).allSatisfy(r -> assertThat(r.stops()).hasSizeLessThanOrEqualTo(2));
    }

    @Test
    void baselinePlacesExpressOrdersFirst() {
        var problem = new RoutingProblem(DEPOT, List.of(
                order(1, 1, new GeoPoint(38.41, 27.10), 800, 1, 0),
                new DeliveryOrder(2, 2, new GeoPoint(38.42, 27.12), 800, 1, true, T0.plusHours(5))),
                List.of(vehicle(1, 1200, 10)));

        RoutingPlan plan = planner.baseline(problem);

        assertThat(plan.droppedOrderIds()).containsExactly(1L);
        assertThat(plan.routes().getFirst().stops().getFirst().orderIds()).containsExactly(2L);
    }

    @Test
    void optimizerKeepsExpressOrdersWhenSomethingMustBeDropped() {
        var problem = new RoutingProblem(DEPOT, List.of(
                order(1, 1, new GeoPoint(38.41, 27.10), 800, 1, 0),
                new DeliveryOrder(2, 2, new GeoPoint(38.42, 27.12), 800, 1, true, T0.plusHours(5))),
                List.of(vehicle(1, 1200, 10)));

        assertThat(planner.optimize(problem).droppedOrderIds()).containsExactly(1L);
    }

    @Test
    void optimizerUsesFewerVehiclesThanFirstFitWhenPossible() {
        // First Fit küçük aracı önce dener: 1. sipariş küçüğe, diğerleri büyüğe → 2 araç. Tek büyük araç yeterli.
        var problem = new RoutingProblem(DEPOT, List.of(
                order(1, 1, new GeoPoint(38.41, 27.10), 60, 0.5, 0),
                order(2, 2, new GeoPoint(38.42, 27.12), 60, 0.5, 1),
                order(3, 3, new GeoPoint(38.44, 27.14), 60, 0.5, 2)),
                List.of(vehicle(1, 100, 10), vehicle(2, 1000, 10)));

        PlanComparison comparison = planner.compare(problem);

        assertThat(comparison.baseline().metrics().vehicleCount()).isEqualTo(2);
        assertThat(comparison.optimized().metrics().vehicleCount()).isEqualTo(1);
        assertThat(comparison.optimized().routes().getFirst().vehicleId()).isEqualTo(2L);
        assertThat(comparison.vehicleCountDiff()).isEqualTo(-1);
        assertThat(comparison.totalKmDiffPercent()).isNegative();
    }

    @Test
    void optimizerPrefersTheSmallerVehicleWhenTheLoadFits() {
        var problem = new RoutingProblem(DEPOT, List.of(
                order(1, 1, new GeoPoint(38.41, 27.10), 60, 0.5, 0),
                order(2, 2, new GeoPoint(38.42, 27.12), 60, 0.5, 1)),
                List.of(vehicle(7, 8000, 40), vehicle(1, 1200, 10)));

        RoutingPlan plan = planner.optimize(problem);

        assertThat(plan.routes()).singleElement().extracting(VehicleRoute::vehicleId).isEqualTo(1L);
    }

    @Test
    void fixedCostGrowsWithVehicleSize() {
        var problem = new RoutingProblem(DEPOT, List.of(),
                List.of(vehicle(1, 1200, 10), vehicle(4, 3500, 20), vehicle(7, 8000, 40)));
        long[] costs = OrToolsPlanner.fixedCostsMeters(new RoutingInstance(problem, SETTINGS, distances));
        assertThat(costs).containsExactly(50_000L, 66_667L, 100_000L);
    }

    @Test
    void optimizerSeparatesClustersThatFirstFitMixes() {
        // Siparişler batı ve doğu kümeleri arasında dönüşümlü oluşturulmuş; her küme bir araca sığar.
        List<DeliveryOrder> orders = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            boolean west = i % 2 == 0;
            GeoPoint p = west ? new GeoPoint(38.40 + i * 0.005, 26.80) : new GeoPoint(38.40 + i * 0.005, 28.10);
            orders.add(order(i + 1, i + 1, p, 100, 1, i));
        }
        var problem = new RoutingProblem(DEPOT, orders, List.of(vehicle(1, 400, 10), vehicle(2, 400, 10)));

        PlanComparison comparison = planner.compare(problem);

        assertThat(comparison.optimized().metrics().vehicleCount()).isEqualTo(2);
        assertThat(comparison.optimized().metrics().totalKm()).isLessThan(comparison.baseline().metrics().totalKm());
        assertThat(comparison.totalKmDiffPercent()).isLessThan(-10.0);
        comparison.optimized().routes().forEach(route -> {
            Set<Boolean> sides = new HashSet<>();
            route.stops().forEach(s -> sides.add(s.location().lon() < 27.42));
            assertThat(sides).as("bir rota tek kümede kalmalı").hasSize(1);
        });
    }

    @Test
    void emptyProblemGivesEmptyPlans() {
        PlanComparison comparison = planner.compare(new RoutingProblem(DEPOT, List.of(), List.of(vehicle(1, 1, 1))));
        assertThat(comparison.optimized().routes()).isEmpty();
        assertThat(comparison.baseline().metrics().totalKm()).isZero();
        assertThat(comparison.totalKmDiffPercent()).isNull();
        assertThat(comparison.vehicleCountDiff()).isZero();
    }

    @Test
    void rejectsInconsistentInput() {
        assertThatThrownBy(() -> new RoutingProblem(DEPOT, List.of(
                order(1, 1, new GeoPoint(38.41, 27.10), 1, 0.1, 0),
                order(1, 2, new GeoPoint(38.42, 27.10), 1, 0.1, 1)), List.of()))
                .hasMessageContaining("Aynı sipariş");
        assertThatThrownBy(() -> new RoutingProblem(DEPOT, List.of(
                order(1, 1, new GeoPoint(38.41, 27.10), 1, 0.1, 0),
                order(2, 1, new GeoPoint(38.42, 27.10), 1, 0.1, 1)), List.of()))
                .hasMessageContaining("farklı konumlarda");
        assertThatThrownBy(() -> vehicle(1, 0, 10)).isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ özellikler (çok sayıda rastgele senaryo)

    @Test
    void capacityIsNeverExceededAndEveryOrderIsPlannedOrDroppedExactlyOnce() {
        for (int scenario = 0; scenario < 60; scenario++) {
            Random random = new Random(1000 + scenario);
            RoutingProblem problem = randomProblem(random, 5 + random.nextInt(36), 1 + random.nextInt(4));
            int maxStops = random.nextBoolean() ? 0 : 3 + random.nextInt(8);
            var scenarioPlanner = new ShipmentPlanner(SETTINGS.withMaxStopsPerRoute(maxStops)
                    .withSearchLimits(Duration.ofSeconds(30), 150));

            PlanComparison comparison = scenarioPlanner.compare(problem);

            for (RoutingPlan plan : List.of(comparison.baseline(), comparison.optimized())) {
                String context = "senaryo " + scenario + " / " + plan.method();
                assertPlanIsValid(problem, plan, maxStops, context);
            }
        }
    }

    @Test
    void sameInputGivesTheSamePlan() {
        RoutingProblem problem = randomProblem(new Random(77), 40, 3);
        PlanComparison first = planner.compare(problem);
        PlanComparison second = planner.compare(randomProblem(new Random(77), 40, 3));

        assertThat(withoutTimings(second.optimized())).isEqualTo(withoutTimings(first.optimized()));
        assertThat(withoutTimings(second.baseline())).isEqualTo(withoutTimings(first.baseline()));
    }

    // ------------------------------------------------------------------ yardımcılar

    private void assertPlanIsValid(RoutingProblem problem, RoutingPlan plan, int maxStops, String context) {
        Map<Long, DeliveryOrder> byId = new HashMap<>();
        problem.orders().forEach(o -> byId.put(o.orderId(), o));
        Map<Long, VehicleCapacity> vehicles = new HashMap<>();
        problem.vehicles().forEach(v -> vehicles.put(v.vehicleId(), v));

        List<Long> seen = new ArrayList<>(plan.droppedOrderIds());
        Set<Long> usedVehicles = new HashSet<>();
        for (VehicleRoute route : plan.routes()) {
            assertThat(usedVehicles.add(route.vehicleId())).as(context + ": araç tekrar kullanıldı").isTrue();
            VehicleCapacity vehicle = vehicles.get(route.vehicleId());
            double weight = 0;
            double volume = 0;
            GeoPoint previous = problem.depot();
            long distance = 0;
            for (RouteStop stop : route.stops()) {
                for (long orderId : stop.orderIds()) {
                    DeliveryOrder order = byId.get(orderId);
                    assertThat(order.customerId()).as(context).isEqualTo(stop.customerId());
                    weight += order.weightKg();
                    volume += order.volumeM3();
                    seen.add(orderId);
                }
                distance += distances.roadMeters(previous, stop.location());
                previous = stop.location();
            }
            distance += distances.roadMeters(previous, problem.depot());
            assertThat(weight).as(context + ": ağırlık kapasitesi").isLessThanOrEqualTo(vehicle.maxWeightKg());
            assertThat(volume).as(context + ": hacim kapasitesi").isLessThanOrEqualTo(vehicle.maxVolumeM3());
            if (maxStops > 0) {
                assertThat(route.stops()).as(context + ": durak sınırı").hasSizeLessThanOrEqualTo(maxStops);
            }
            assertThat(route.stops()).as(context + ": boş rota").isNotEmpty();
            assertThat(route.distanceM()).as(context + ": rota mesafesi").isEqualTo(distance);
        }
        assertThat(seen).as(context + ": her sipariş tam bir kez")
                .containsExactlyInAnyOrderElementsOf(byId.keySet());
        assertThat(plan.metrics().droppedOrderCount()).isEqualTo(plan.droppedOrderIds().size());
        assertThat(plan.metrics().vehicleCount()).isEqualTo(plan.routes().size());
    }

    private static RoutingProblem randomProblem(Random random, int orderCount, int vehicleCount) {
        int customerCount = Math.max(1, orderCount * 3 / 4);
        List<GeoPoint> customers = new ArrayList<>();
        for (int c = 0; c < customerCount; c++) {
            customers.add(new GeoPoint(37.9 + random.nextDouble() * 1.2, 26.8 + random.nextDouble() * 1.6));
        }
        List<DeliveryOrder> orders = new ArrayList<>();
        for (int i = 0; i < orderCount; i++) {
            int customer = random.nextInt(customerCount);
            boolean heavy = random.nextDouble() < 0.1;
            double weight = heavy ? 300 + random.nextDouble() * 1500 : 1 + random.nextDouble() * 120;
            double volume = heavy ? 2 + random.nextDouble() * 12 : 0.001 + random.nextDouble() * 1.5;
            orders.add(new DeliveryOrder(i + 1, customer + 1, customers.get(customer), weight, volume,
                    random.nextDouble() < 0.15, T0.plusMinutes(random.nextInt(600))));
        }
        List<VehicleCapacity> vehicles = new ArrayList<>();
        for (int v = 0; v < vehicleCount; v++) {
            int type = random.nextInt(3);
            vehicles.add(vehicle(v + 1, new double[] {1200, 3500, 8000}[type], new double[] {10, 20, 40}[type]));
        }
        return new RoutingProblem(DEPOT, orders, vehicles);
    }

    private static RoutingPlan withoutTimings(RoutingPlan plan) {
        PlanMetrics m = plan.metrics();
        return new RoutingPlan(plan.method(), plan.routes(), plan.droppedOrderIds(), new PlanMetrics(m.vehicleCount(),
                m.totalKm(), m.avgWeightUtilization(), m.avgVolumeUtilization(), m.droppedOrderCount(), 0));
    }

    private RoutingPlan solve(PlanningMethod method, RoutingProblem problem) {
        Function<RoutingProblem, RoutingPlan> solver = method == PlanningMethod.BASELINE
                ? planner::baseline
                : planner::optimize;
        return solver.apply(problem);
    }

    private static DeliveryOrder order(long id, long customerId, GeoPoint location, double weightKg, double volumeM3,
            int minutesAfterStart) {
        return new DeliveryOrder(id, customerId, location, weightKg, volumeM3, false, T0.plusMinutes(minutesAfterStart));
    }

    private static VehicleCapacity vehicle(long id, double maxWeightKg, double maxVolumeM3) {
        return new VehicleCapacity(id, maxWeightKg, maxVolumeM3);
    }
}
