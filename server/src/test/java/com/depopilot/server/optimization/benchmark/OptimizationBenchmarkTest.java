package com.depopilot.server.optimization.benchmark;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.optimization.geo.RoadNetwork;
import com.depopilot.server.optimization.picking.PickPoint;
import com.depopilot.server.optimization.picking.PickRoute;
import com.depopilot.server.optimization.picking.PickRouteMethod;
import com.depopilot.server.optimization.picking.PickRouter;
import com.depopilot.server.optimization.picking.PickingLayout;
import com.depopilot.server.optimization.routing.DeliveryOrder;
import com.depopilot.server.optimization.routing.PlanComparison;
import com.depopilot.server.optimization.routing.PlanMetrics;
import com.depopilot.server.optimization.routing.RoutingPlan;
import com.depopilot.server.optimization.routing.RoutingProblem;
import com.depopilot.server.optimization.routing.RoutingSettings;
import com.depopilot.server.optimization.routing.ShipmentPlanner;
import com.depopilot.server.warehouse.WarehouseLayout;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Faz 4 benchmark koşucusu: basit yöntem ile OR-Tools'u (sevkiyat) ve üç toplama yöntemini farklı seed'ler ve
 * boyutlarla kıyaslar; sonuçları {@code eval/results/optimization.csv} ve {@code eval/results/picking.csv}'ye yazar.
 *
 * <p>Normal test koşusunda çalışmaz ({@code benchmark} etiketi). Çalıştırmak için:
 * {@code ./mvnw -pl server test -Pbenchmark}
 */
@Tag("benchmark")
class OptimizationBenchmarkTest {

    static final long[] SEEDS = {1, 2, 3, 4, 5};
    static final int[] ORDER_COUNTS = {50, 100, 200};
    static final int[] PICK_COUNTS = {10, 20, 40};

    private static final Path RESULTS = Path.of(System.getProperty("depopilot.eval.dir", "../eval/results"));

    @Test
    void shipmentPlanning() throws IOException {
        RoutingSettings settings = RoutingSettings.DEFAULTS;
        ShipmentPlanner planner = new ShipmentPlanner(settings, roads(settings));
        List<String> rows = new ArrayList<>();
        rows.add("seed,orders,stops,vehicles_available,method,vehicles_used,total_km,avg_weight_util_pct,"
                + "avg_volume_util_pct,dropped_orders,solve_ms,km_vs_baseline_pct,vehicles_vs_baseline");
        for (int orders : ORDER_COUNTS) {
            for (long seed : SEEDS) {
                RoutingProblem problem = BenchmarkInstances.routing(seed, orders);
                long stops = problem.orders().stream().mapToLong(DeliveryOrder::customerId).distinct().count();
                PlanComparison comparison = planner.compare(problem);
                rows.add(row(seed, orders, stops, problem, comparison.baseline(), 0.0, 0));
                rows.add(row(seed, orders, stops, problem, comparison.optimized(), comparison.totalKmDiffPercent(),
                        comparison.vehicleCountDiff()));
                assertThat(comparison.optimized().metrics().totalKm()).isPositive();
            }
        }
        write("optimization.csv", rows);
    }

    @Test
    void pickRouting() throws IOException {
        WarehouseLayout warehouse = WarehouseLayout.DEFAULT;
        PickRouter router = new PickRouter(
                new PickingLayout(0, warehouse.backAisleY(), warehouse.packingStationX()));
        List<String> rows = new ArrayList<>();
        rows.add("seed,picks,method,distance_m,vs_entry_order_pct");
        for (int picks : PICK_COUNTS) {
            for (long seed : SEEDS) {
                List<PickPoint> points = BenchmarkInstances.picks(seed, picks);
                Map<PickRouteMethod, PickRoute> routes = router.compare(points);
                double entry = routes.get(PickRouteMethod.ENTRY_ORDER).distanceM();
                for (PickRoute route : routes.values()) {
                    rows.add(String.format(Locale.ROOT, "%d,%d,%s,%.2f,%.1f", seed, picks, route.method(),
                            route.distanceM(), (route.distanceM() - entry) / entry * 100));
                }
                assertThat(routes.get(PickRouteMethod.NEAREST_NEIGHBOR_2OPT).distanceM()).isLessThan(entry);
            }
        }
        write("picking.csv", rows);
    }

    /** Sunucuyla aynı gömülü yol ağı. */
    private static RoadNetwork roads(RoutingSettings settings) throws IOException {
        try (InputStream file = OptimizationBenchmarkTest.class.getResourceAsStream("/roads/ege.txt.gz")) {
            return RoadNetwork.read(file, settings.roadFactor());
        }
    }

    private static String row(long seed, int orders, long stops, RoutingProblem problem, RoutingPlan plan,
            Double kmDiff, int vehicleDiff) {
        PlanMetrics m = plan.metrics();
        return String.format(Locale.ROOT, "%d,%d,%d,%d,%s,%d,%.2f,%.1f,%.1f,%d,%d,%.1f,%d", seed, orders, stops,
                problem.vehicles().size(), plan.method(), m.vehicleCount(), m.totalKm(),
                m.avgWeightUtilization() * 100, m.avgVolumeUtilization() * 100, m.droppedOrderCount(), m.solveMs(),
                kmDiff == null ? 0.0 : kmDiff, vehicleDiff);
    }

    private static void write(String file, List<String> rows) throws IOException {
        Files.createDirectories(RESULTS);
        Path target = RESULTS.resolve(file);
        Files.write(target, rows, StandardCharsets.UTF_8);
        System.out.println("Benchmark sonucu yazıldı: " + target.toAbsolutePath().normalize());
    }
}
