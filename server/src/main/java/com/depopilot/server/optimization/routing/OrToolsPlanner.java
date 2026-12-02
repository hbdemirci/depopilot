package com.depopilot.server.optimization.routing;

import com.depopilot.server.optimization.routing.RoutingInstance.Stop;
import com.google.ortools.Loader;
import com.google.ortools.constraintsolver.Assignment;
import com.google.ortools.constraintsolver.FirstSolutionStrategy;
import com.google.ortools.constraintsolver.LocalSearchMetaheuristic;
import com.google.ortools.constraintsolver.RoutingIndexManager;
import com.google.ortools.constraintsolver.RoutingModel;
import com.google.ortools.constraintsolver.RoutingSearchParameters;
import com.google.ortools.constraintsolver.main;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * OR-Tools ile kapasiteli araç rotalama (spec 7.2-B):
 * <ul>
 *   <li>Ağırlık (gram) ve hacim (litre) boyutları, araç başına kapasiteyle
 *       ({@code addDimensionWithVehicleCapacity}); isteğe bağlı durak sayısı boyutu.</li>
 *   <li>Tüm araçlar depodan çıkar ve depoya döner; yay maliyeti yol mesafesidir (metre).</li>
 *   <li>Kullanılan her araca sabit maliyet (araç büyüdükçe artar): araç sayısı azaltılır, yük küçük araca
 *       sığıyorsa büyük araç seçilmez.</li>
 *   <li>Her durak için cezalı disjunction: sığmayan duraklar bırakılır. Ceza, herhangi bir sapmadan ve sabit araç
 *       maliyetinden büyüktür; yani durak ancak gerçekten sığmıyorsa bırakılır. Ekspres siparişlerin cezası iki
 *       katıdır (gerekirse önce normal siparişler bırakılır).</li>
 *   <li>İlk çözüm {@code PATH_CHEAPEST_ARC}, yerel arama {@code GUIDED_LOCAL_SEARCH}; çözüm sayısı ve süre
 *       sınırıyla durur.</li>
 * </ul>
 */
final class OrToolsPlanner {

    /** Sipariş başına bırakma cezası (metre cinsinden; 10.000 km). */
    static final long DROP_PENALTY_PER_ORDER = 10_000_000L;

    private OrToolsPlanner() {
    }

    static RoutingPlan solve(RoutingInstance instance) {
        long started = System.nanoTime();
        if (instance.stops.isEmpty() || instance.vehicleCount() == 0) {
            List<List<Integer>> empty = new ArrayList<>();
            for (int v = 0; v < instance.vehicleCount(); v++) {
                empty.add(List.of());
            }
            return instance.toPlan(PlanningMethod.OR_TOOLS, empty, 0);
        }
        Loader.loadNativeLibraries();

        int nodeCount = instance.stops.size() + 1;
        int vehicles = instance.vehicleCount();
        RoutingSettings settings = instance.settings;
        RoutingIndexManager manager = new RoutingIndexManager(nodeCount, vehicles, 0);
        RoutingModel routing = new RoutingModel(manager);
        try {
            long[][] distances = instance.distances;
            int distance = routing.registerTransitCallback(
                    (from, to) -> distances[manager.indexToNode(from)][manager.indexToNode(to)]);
            routing.setArcCostEvaluatorOfAllVehicles(distance);

            long[] weightDemand = new long[nodeCount];
            long[] volumeDemand = new long[nodeCount];
            for (int node = 1; node < nodeCount; node++) {
                weightDemand[node] = instance.stopAt(node).weightG();
                volumeDemand[node] = instance.stopAt(node).volumeL();
            }
            int weight = routing.registerUnaryTransitCallback(index -> weightDemand[manager.indexToNode(index)]);
            routing.addDimensionWithVehicleCapacity(weight, 0, instance.weightCapacityG, true, "weight");
            int volume = routing.registerUnaryTransitCallback(index -> volumeDemand[manager.indexToNode(index)]);
            routing.addDimensionWithVehicleCapacity(volume, 0, instance.volumeCapacityL, true, "volume");
            if (settings.maxStopsPerRoute() > 0) {
                int stopCount = routing.registerUnaryTransitCallback(
                        index -> manager.indexToNode(index) == 0 ? 0 : 1);
                long[] maxStops = new long[vehicles];
                Arrays.fill(maxStops, settings.maxStopsPerRoute());
                routing.addDimensionWithVehicleCapacity(stopCount, 0, maxStops, true, "stops");
            }

            long[] fixedCosts = fixedCostsMeters(instance);
            for (int v = 0; v < vehicles; v++) {
                routing.setFixedCostOfVehicle(fixedCosts[v], v);
            }
            for (int node = 1; node < nodeCount; node++) {
                routing.addDisjunction(new long[] {manager.nodeToIndex(node)}, dropPenalty(instance.stopAt(node)));
            }

            Assignment solution = routing.solveWithParameters(searchParameters(settings));
            if (solution == null) {
                throw new IllegalStateException("OR-Tools çözüm bulamadı: " + routing.status());
            }
            List<List<Integer>> routes = new ArrayList<>(vehicles);
            for (int v = 0; v < vehicles; v++) {
                List<Integer> nodes = new ArrayList<>();
                long index = solution.value(routing.nextVar(routing.start(v)));
                while (!routing.isEnd(index)) {
                    nodes.add(manager.indexToNode(index));
                    index = solution.value(routing.nextVar(index));
                }
                routes.add(nodes);
            }
            return instance.toPlan(PlanningMethod.OR_TOOLS, routes, (System.nanoTime() - started) / 1_000_000);
        } finally {
            routing.delete();
            manager.delete();
        }
    }

    /**
     * Araç başına sabit maliyet, metre. Büyük araç daha pahalıdır: filodaki en küçük hacimli araç taban maliyeti
     * ({@link RoutingSettings#fixedCostPerVehicleKm()}), en büyüğü iki katını öder; aradakiler hacme göre doğrusal.
     * Böylece yük küçük araca sığıyorsa kamyon seçilmez.
     */
    static long[] fixedCostsMeters(RoutingInstance instance) {
        List<VehicleCapacity> vehicles = instance.problem.vehicles();
        double min = vehicles.stream().mapToDouble(VehicleCapacity::maxVolumeM3).min().orElse(0);
        double max = vehicles.stream().mapToDouble(VehicleCapacity::maxVolumeM3).max().orElse(0);
        double base = instance.settings.fixedCostPerVehicleKm() * 1000;
        return vehicles.stream().mapToLong(v -> {
            double sizeFactor = max > min ? (v.maxVolumeM3() - min) / (max - min) : 0;
            return Math.round(base * (1 + sizeFactor));
        }).toArray();
    }

    private static long dropPenalty(Stop stop) {
        long units = stop.orders().stream().mapToLong(o -> o.express() ? 2 : 1).sum();
        return DROP_PENALTY_PER_ORDER * units;
    }

    private static RoutingSearchParameters searchParameters(RoutingSettings settings) {
        Duration limit = settings.timeLimit();
        RoutingSearchParameters.Builder builder = main.defaultRoutingSearchParameters().toBuilder()
                .setFirstSolutionStrategy(FirstSolutionStrategy.Value.PATH_CHEAPEST_ARC)
                .setLocalSearchMetaheuristic(LocalSearchMetaheuristic.Value.GUIDED_LOCAL_SEARCH)
                .setTimeLimit(com.google.protobuf.Duration.newBuilder()
                        .setSeconds(limit.getSeconds())
                        .setNanos(limit.getNano())
                        .build());
        if (settings.solutionLimit() > 0) {
            builder.setSolutionLimit(settings.solutionLimit());
        }
        return builder.build();
    }
}
