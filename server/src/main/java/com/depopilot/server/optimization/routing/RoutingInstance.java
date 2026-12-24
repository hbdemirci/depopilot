package com.depopilot.server.optimization.routing;

import com.depopilot.server.optimization.geo.GeoPoint;
import com.depopilot.server.optimization.geo.RoadDistances;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * İki yöntemin ortak kullandığı hazırlanmış problem: aynı müşterinin siparişleri tek durakta birleşir, mesafe
 * matrisi bir kez hesaplanır, kapasite ve talepler OR-Tools için tam sayıya çevrilir.
 *
 * <p>Düğüm 0 depodur; düğüm {@code i} ({@code i ≥ 1}) {@code stops.get(i - 1)} durağıdır. Duraklar müşteri
 * kimliğine göre sıralıdır (deterministik düğüm numaraları). Talepler yukarı, kapasiteler aşağı yuvarlanır;
 * böylece tam sayı birimlerde kapasiteye uyan bir rota gerçek (kg, m³) değerlerde de kapasiteyi aşmaz.
 */
final class RoutingInstance {

    /** kg → gram, m³ → litre. */
    static final double UNIT_SCALE = 1000.0;
    private static final double EPSILON = 1e-6;

    record Stop(long customerId, GeoPoint location, List<DeliveryOrder> orders, double weightKg, double volumeM3,
            long weightG, long volumeL, boolean express, LocalDateTime firstCreatedAt) {

        List<Long> orderIds() {
            return orders.stream().map(DeliveryOrder::orderId).toList();
        }
    }

    final RoutingProblem problem;
    final RoutingSettings settings;
    final List<Stop> stops;
    /** Metre; tek yönlü yollar yüzünden simetrik olmayabilir. */
    final long[][] distances;
    final long[] weightCapacityG;
    final long[] volumeCapacityL;

    RoutingInstance(RoutingProblem problem, RoutingSettings settings, RoadDistances roads) {
        this.problem = problem;
        this.settings = settings;
        this.stops = buildStops(problem.orders());

        List<GeoPoint> points = new ArrayList<>(stops.size() + 1);
        points.add(problem.depot());
        stops.forEach(s -> points.add(s.location()));
        this.distances = roads.matrix(points);

        List<VehicleCapacity> vehicles = problem.vehicles();
        this.weightCapacityG = vehicles.stream().mapToLong(v -> floorUnits(v.maxWeightKg())).toArray();
        this.volumeCapacityL = vehicles.stream().mapToLong(v -> floorUnits(v.maxVolumeM3())).toArray();
    }

    private static List<Stop> buildStops(List<DeliveryOrder> orders) {
        Map<Long, List<DeliveryOrder>> byCustomer = new TreeMap<>();
        for (DeliveryOrder order : orders) {
            byCustomer.computeIfAbsent(order.customerId(), k -> new ArrayList<>()).add(order);
        }
        List<Stop> result = new ArrayList<>(byCustomer.size());
        byCustomer.forEach((customerId, customerOrders) -> {
            customerOrders.sort(Comparator.comparingLong(DeliveryOrder::orderId));
            double weight = customerOrders.stream().mapToDouble(DeliveryOrder::weightKg).sum();
            double volume = customerOrders.stream().mapToDouble(DeliveryOrder::volumeM3).sum();
            boolean express = customerOrders.stream().anyMatch(DeliveryOrder::express);
            LocalDateTime first = customerOrders.stream().map(DeliveryOrder::createdAt)
                    .min(Comparator.naturalOrder()).orElseThrow();
            result.add(new Stop(customerId, customerOrders.getFirst().location(), List.copyOf(customerOrders),
                    weight, volume, ceilUnits(weight), ceilUnits(volume), express, first));
        });
        return List.copyOf(result);
    }

    static long ceilUnits(double value) {
        return (long) Math.ceil(value * UNIT_SCALE - EPSILON);
    }

    static long floorUnits(double value) {
        return (long) Math.floor(value * UNIT_SCALE + EPSILON);
    }

    int vehicleCount() {
        return problem.vehicles().size();
    }

    Stop stopAt(int node) {
        return stops.get(node - 1);
    }

    /** Depodan çıkıp düğümleri sırayla gezip depoya dönen rotanın uzunluğu, metre. */
    long routeDistance(List<Integer> nodes) {
        long total = 0;
        int previous = 0;
        for (int node : nodes) {
            total += distances[previous][node];
            previous = node;
        }
        return total + distances[previous][0];
    }

    /** Araç başına düğüm listelerinden planı kurar; hiçbir rotada olmayan duraklar bırakılmış sayılır. */
    RoutingPlan toPlan(PlanningMethod method, List<List<Integer>> nodesByVehicle, long solveMs) {
        boolean[] served = new boolean[stops.size() + 1];
        List<VehicleRoute> routes = new ArrayList<>();
        for (int v = 0; v < nodesByVehicle.size(); v++) {
            List<Integer> nodes = nodesByVehicle.get(v);
            if (nodes.isEmpty()) {
                continue;
            }
            List<RouteStop> routeStops = new ArrayList<>(nodes.size());
            double weight = 0;
            double volume = 0;
            for (int node : nodes) {
                if (served[node]) {
                    throw new IllegalStateException("Durak iki kez planlandı: düğüm " + node);
                }
                served[node] = true;
                Stop stop = stopAt(node);
                routeStops.add(new RouteStop(routeStops.size() + 1, stop.customerId(), stop.location(),
                        stop.orderIds(), PlanMetrics.round(stop.weightKg(), 3), PlanMetrics.round(stop.volumeM3(), 4)));
                weight += stop.weightKg();
                volume += stop.volumeM3();
            }
            VehicleCapacity vehicle = problem.vehicles().get(v);
            routes.add(new VehicleRoute(vehicle.vehicleId(), routeStops, PlanMetrics.round(weight, 3),
                    PlanMetrics.round(volume, 4), routeDistance(nodes),
                    PlanMetrics.round(weight / vehicle.maxWeightKg(), 4),
                    PlanMetrics.round(volume / vehicle.maxVolumeM3(), 4)));
        }
        List<Long> dropped = new ArrayList<>();
        for (int node = 1; node <= stops.size(); node++) {
            if (!served[node]) {
                dropped.addAll(stopAt(node).orderIds());
            }
        }
        dropped.sort(Comparator.naturalOrder());
        return new RoutingPlan(method, routes, dropped, PlanMetrics.of(routes, dropped.size(), solveMs));
    }
}
