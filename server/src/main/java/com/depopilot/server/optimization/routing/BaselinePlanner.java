package com.depopilot.server.optimization.routing;

import com.depopilot.server.optimization.routing.RoutingInstance.Stop;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Karşılaştırma için basit yöntem (spec 7.2-A):
 * <ol>
 *   <li>Duraklar önceliğe (ekspres önce) ve oluşturulma sırasına göre dizilir.</li>
 *   <li>First Fit: her durak, ağırlık, hacim ve durak sayısı kısıtına uyan ilk araca konur; hiçbirine sığmazsa
 *       bırakılır.</li>
 *   <li>Her aracın rotası depodan başlayan en yakın komşu sezgiseliyle sıralanır.</li>
 * </ol>
 */
final class BaselinePlanner {

    private BaselinePlanner() {
    }

    static RoutingPlan solve(RoutingInstance instance) {
        long started = System.nanoTime();
        int vehicles = instance.vehicleCount();
        int maxStops = instance.settings.maxStopsPerRoute();
        long[] weight = new long[vehicles];
        long[] volume = new long[vehicles];
        List<List<Integer>> assigned = new ArrayList<>(vehicles);
        for (int v = 0; v < vehicles; v++) {
            assigned.add(new ArrayList<>());
        }

        for (int node : placementOrder(instance)) {
            Stop stop = instance.stopAt(node);
            for (int v = 0; v < vehicles; v++) {
                boolean fits = weight[v] + stop.weightG() <= instance.weightCapacityG[v]
                        && volume[v] + stop.volumeL() <= instance.volumeCapacityL[v]
                        && (maxStops == 0 || assigned.get(v).size() < maxStops);
                if (fits) {
                    weight[v] += stop.weightG();
                    volume[v] += stop.volumeL();
                    assigned.get(v).add(node);
                    break;
                }
            }
        }

        List<List<Integer>> routes = assigned.stream().map(nodes -> nearestNeighbor(instance, nodes)).toList();
        return instance.toPlan(PlanningMethod.BASELINE, routes, (System.nanoTime() - started) / 1_000_000);
    }

    private static List<Integer> placementOrder(RoutingInstance instance) {
        Comparator<Integer> byPriority = Comparator
                .comparing((Integer node) -> !instance.stopAt(node).express())
                .thenComparing(node -> instance.stopAt(node).firstCreatedAt())
                .thenComparingLong(node -> instance.stopAt(node).customerId());
        return IntStream.rangeClosed(1, instance.stops.size()).boxed().sorted(byPriority).toList();
    }

    /** Depodan başlayarak her adımda en yakın ziyaret edilmemiş durağa gider (eşitlikte küçük düğüm). */
    static List<Integer> nearestNeighbor(RoutingInstance instance, List<Integer> nodes) {
        List<Integer> remaining = new ArrayList<>(nodes);
        remaining.sort(Comparator.naturalOrder());
        List<Integer> route = new ArrayList<>(nodes.size());
        int current = 0;
        while (!remaining.isEmpty()) {
            int bestIndex = 0;
            for (int i = 1; i < remaining.size(); i++) {
                if (instance.distances[current][remaining.get(i)]
                        < instance.distances[current][remaining.get(bestIndex)]) {
                    bestIndex = i;
                }
            }
            current = remaining.remove(bestIndex);
            route.add(current);
        }
        return route;
    }
}
