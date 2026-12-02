package com.depopilot.server.optimization.picking;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Depo içi toplama rotası. Tüm yöntemler paketleme istasyonundan başlar ve ona döner. Saf Java ve deterministiktir.
 */
public final class PickRouter {

    private static final double EPSILON = 1e-9;

    private final PickingLayout layout;

    public PickRouter(PickingLayout layout) {
        this.layout = Objects.requireNonNull(layout, "layout");
    }

    public PickRoute route(List<PickPoint> picks, PickRouteMethod method) {
        return switch (method) {
            case ENTRY_ORDER -> new PickRoute(method, ids(picks), round(tourDistance(picks)));
            case S_SHAPE -> sShape(picks);
            case NEAREST_NEIGHBOR_2OPT -> nearestNeighborTwoOpt(picks);
        };
    }

    /** Üç yöntemi aynı kalemler için çalıştırır. */
    public Map<PickRouteMethod, PickRoute> compare(List<PickPoint> picks) {
        Map<PickRouteMethod, PickRoute> result = new EnumMap<>(PickRouteMethod.class);
        for (PickRouteMethod method : PickRouteMethod.values()) {
            result.put(method, route(picks, method));
        }
        return result;
    }

    /** İstasyon → kalemler (verilen sırayla) → istasyon. */
    public double tourDistance(List<PickPoint> sequence) {
        if (sequence.isEmpty()) {
            return 0;
        }
        double total = layout.distanceFromStation(sequence.getFirst());
        for (int i = 1; i < sequence.size(); i++) {
            total += layout.distance(sequence.get(i - 1), sequence.get(i));
        }
        return total + layout.distanceFromStation(sequence.getLast());
    }

    // ------------------------------------------------------------------ S-shape

    /**
     * Toplama yapılacak koridorlar soldan sağa (ya da sağdan sola, hangisi kısaysa) sırayla gezilir. Önden girilen
     * koridor arkaya kadar, arkadan girilen koridor öne kadar geçilir. Koridor sayısı tekse son koridora önden
     * girilir, en uzaktaki kaleme kadar gidilip geri dönülür.
     */
    private PickRoute sShape(List<PickPoint> picks) {
        if (picks.isEmpty()) {
            return new PickRoute(PickRouteMethod.S_SHAPE, List.of(), 0);
        }
        TreeMap<Double, List<PickPoint>> byAisle = new TreeMap<>();
        for (PickPoint p : picks) {
            byAisle.computeIfAbsent(p.x(), k -> new ArrayList<>()).add(p);
        }
        List<List<PickPoint>> leftToRight = new ArrayList<>(byAisle.values());
        List<List<PickPoint>> rightToLeft = new ArrayList<>(byAisle.descendingMap().values());
        PickRoute forward = sShapeInOrder(leftToRight);
        PickRoute backward = sShapeInOrder(rightToLeft);
        return backward.distanceM() < forward.distanceM() - EPSILON ? backward : forward;
    }

    private PickRoute sShapeInOrder(List<List<PickPoint>> aisles) {
        List<Long> sequence = new ArrayList<>();
        double distance = 0;
        double x = layout.stationX();
        boolean atFront = true;
        for (int i = 0; i < aisles.size(); i++) {
            List<PickPoint> aisle = new ArrayList<>(aisles.get(i));
            aisle.sort(Comparator.comparingDouble(PickPoint::y).thenComparingLong(PickPoint::id));
            double aisleX = aisle.getFirst().x();
            distance += Math.abs(x - aisleX);
            x = aisleX;
            boolean last = i == aisles.size() - 1;
            if (atFront && last) {
                double farthest = aisle.getLast().y();
                distance += 2 * (farthest - layout.frontY());
                aisle.forEach(p -> sequence.add(p.id()));
            } else if (atFront) {
                distance += layout.aisleLength();
                aisle.forEach(p -> sequence.add(p.id()));
                atFront = false;
            } else {
                distance += layout.aisleLength();
                aisle.reversed().forEach(p -> sequence.add(p.id()));
                atFront = true;
            }
        }
        distance += Math.abs(x - layout.stationX());
        return new PickRoute(PickRouteMethod.S_SHAPE, sequence, round(distance));
    }

    // ------------------------------------------------------------------ en yakın komşu + 2-opt

    private PickRoute nearestNeighborTwoOpt(List<PickPoint> picks) {
        int n = picks.size();
        if (n == 0) {
            return new PickRoute(PickRouteMethod.NEAREST_NEIGHBOR_2OPT, List.of(), 0);
        }
        double[][] d = matrix(picks); // düğüm 0 = istasyon, düğüm i = picks[i-1]

        // En yakın komşu (eşitlikte küçük düğüm)
        int[] tour = new int[n + 2]; // tour[0] = tour[n+1] = 0 (istasyon)
        boolean[] visited = new boolean[n + 1];
        int current = 0;
        for (int position = 1; position <= n; position++) {
            int best = -1;
            for (int node = 1; node <= n; node++) {
                if (!visited[node] && (best < 0 || d[current][node] < d[current][best] - EPSILON)) {
                    best = node;
                }
            }
            visited[best] = true;
            tour[position] = best;
            current = best;
        }

        // 2-opt: bir kesit ters çevrildiğinde tur kısalıyorsa uygula; iyileşme kalmayana kadar tekrarla.
        boolean improved = true;
        while (improved) {
            improved = false;
            for (int i = 1; i < n; i++) {
                for (int k = i + 1; k <= n; k++) {
                    double delta = d[tour[i - 1]][tour[k]] + d[tour[i]][tour[k + 1]]
                            - d[tour[i - 1]][tour[i]] - d[tour[k]][tour[k + 1]];
                    if (delta < -EPSILON) {
                        reverse(tour, i, k);
                        improved = true;
                    }
                }
            }
        }

        List<PickPoint> ordered = new ArrayList<>(n);
        for (int position = 1; position <= n; position++) {
            ordered.add(picks.get(tour[position] - 1));
        }
        return new PickRoute(PickRouteMethod.NEAREST_NEIGHBOR_2OPT, ids(ordered), round(tourDistance(ordered)));
    }

    private double[][] matrix(List<PickPoint> picks) {
        int n = picks.size();
        double[][] d = new double[n + 1][n + 1];
        for (int i = 1; i <= n; i++) {
            d[0][i] = d[i][0] = layout.distanceFromStation(picks.get(i - 1));
            for (int j = i + 1; j <= n; j++) {
                d[i][j] = d[j][i] = layout.distance(picks.get(i - 1), picks.get(j - 1));
            }
        }
        return d;
    }

    private static void reverse(int[] tour, int from, int to) {
        while (from < to) {
            int tmp = tour[from];
            tour[from++] = tour[to];
            tour[to--] = tmp;
        }
    }

    private static List<Long> ids(List<PickPoint> picks) {
        return picks.stream().map(PickPoint::id).toList();
    }

    private static double round(double meters) {
        return Math.round(meters * 100) / 100.0;
    }
}
