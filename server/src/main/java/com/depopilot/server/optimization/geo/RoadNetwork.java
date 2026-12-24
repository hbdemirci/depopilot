package com.depopilot.server.optimization.geo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.zip.GZIPInputStream;

/**
 * Gerçek yol ağı üzerinde en hızlı yol (ADR-013). Ağ, OpenStreetMap'in otoyol–ilçe yolu sınıflarından üretilmiş
 * gömülü bir dosyadan okunur ({@code scripts/build-road-network.mjs}); hesap internete çıkmaz ve deterministiktir.
 * Dosyada her kavşaktan her kavşağa gidilebilir (üretici bağlantısız parçaları atar).
 *
 * <ul>
 *   <li>Nokta, en yakın yolun üzerine izdüşürülür. Yolla nokta arasındaki kısa parça (ağda olmayan mahalle sokakları)
 *       kuş uçuşu × yol katsayısıyla eklenir. Otoyola doğrudan girilemez; kavşaktan girilir.</li>
 *   <li>Yol, sınıfların ortalama hızına göre en kısa sürede varılan yoldur (Dijkstra); dönen değer o yolun
 *       uzunluğudur. En kısa yol yerine en hızlı yol seçilir, çünkü kamyon dağ yolundan değil ana yoldan gider.</li>
 *   <li>Tek yönlere uyulur; dönüş yasakları ve trafik bilinmez.</li>
 *   <li>Yola {@value #MAX_ACCESS_M} m'den uzak nokta ağın dışında sayılır ve o çift için {@link DistanceCalculator}
 *       kullanılır.</li>
 * </ul>
 */
public final class RoadNetwork implements RoadDistances {

    static final int MAX_ACCESS_M = 5_000;

    private static final double CELL_DEG = 0.02;
    /** Bir hücrenin en kısa kenarı (boylam yönünde, ~40° enlemde); halka taramasının durma ölçütü. */
    private static final double CELL_MIN_M = 1_650;
    private static final int NONE = Integer.MIN_VALUE;
    private static final int START = Integer.MIN_VALUE + 1;

    private final DistanceCalculator fallback;
    private final int nodeCount;
    private final List<Edge> edges;
    /** Düğüm {@code n}'den çıkan kollar: {@code arcs[firstArc[n]] … arcs[firstArc[n + 1] - 1]}; ters yön {@code ~kenar}. */
    private final int[] firstArc;
    private final int[] arcs;
    private final Map<Long, int[]> grid;

    private enum RoadClass {
        MOTORWAY("M", 85), TRUNK("T", 70), PRIMARY("P", 55), SECONDARY("S", 45), TERTIARY("U", 35);

        final String code;
        final int speedKmh;

        RoadClass(String code, int speedKmh) {
            this.code = code;
            this.speedKmh = speedKmh;
        }

        static RoadClass of(String code) {
            return Arrays.stream(values()).filter(c -> c.code.equals(code)).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Bilinmeyen yol sınıfı: " + code));
        }
    }

    /** İki kavşak arasındaki yol parçası; çizgi {@code from}'dan {@code to}'ya doğrudur. */
    private record Edge(int from, int to, RoadClass roadClass, boolean oneway, int meters, List<GeoPoint> line) {

        long millis(double distanceM) {
            return Math.round(distanceM * 3600 / roadClass.speedKmh);
        }

        /** Çizgi köşelerinin yol başından uzaklığı; sadeleştirilmiş çizgi gerçek uzunluğa ölçeklenir. */
        double[] positions() {
            double[] result = new double[line.size()];
            for (int i = 1; i < result.length; i++) {
                result[i] = result[i - 1] + DistanceCalculator.haversineMeters(line.get(i - 1), line.get(i));
            }
            double drawn = result[result.length - 1];
            for (int i = 1; i < result.length; i++) {
                result[i] = drawn == 0 ? meters : result[i] * meters / drawn;
            }
            result[result.length - 1] = meters;
            return result;
        }
    }

    /** Noktanın ağdaki yeri: kenar, kenar başından uzaklık, yol üzerindeki nokta ve yola uzaklık. */
    private record Snap(int edge, double alongM, GeoPoint at, double accessM) {
    }

    /** Hedefe varış; {@code node} hedef kenara girilen kavşak, kavşağa uğranmadıysa {@code -1}. */
    private record Arrival(long millis, double meters, int node) {
    }

    private RoadNetwork(int nodeCount, List<Edge> edges, double roadFactor) {
        this.fallback = new DistanceCalculator(roadFactor);
        this.nodeCount = nodeCount;
        this.edges = edges;

        int[] first = new int[nodeCount + 1];
        for (Edge edge : edges) {
            first[edge.from + 1]++;
            if (!edge.oneway) {
                first[edge.to + 1]++;
            }
        }
        Arrays.parallelPrefix(first, Integer::sum);
        int[] next = Arrays.copyOf(first, nodeCount);
        int[] all = new int[first[nodeCount]];
        for (int e = 0; e < edges.size(); e++) {
            Edge edge = edges.get(e);
            all[next[edge.from]++] = e;
            if (!edge.oneway) {
                all[next[edge.to]++] = ~e;
            }
        }
        this.firstArc = first;
        this.arcs = all;
        this.grid = buildGrid(edges);
    }

    // ------------------------------------------------------------------ dosya

    /** Gzip'li ağ dosyasını okur (biçim: {@code scripts/build-road-network.mjs}). */
    public static RoadNetwork read(InputStream gzip, double roadFactor) throws IOException {
        try (var reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(gzip),
                StandardCharsets.UTF_8))) {
            return parse(reader.lines().filter(line -> !line.startsWith("#")).toList(), roadFactor);
        }
    }

    static RoadNetwork parse(List<String> lines, double roadFactor) {
        String[] header = lines.getFirst().split("\t");
        int nodeCount = Integer.parseInt(header[1]);
        int edgeCount = Integer.parseInt(header[3]);
        List<Edge> edges = new ArrayList<>(edgeCount);
        for (String line : lines.subList(1, lines.size())) {
            String[] f = line.split("\t", 6);
            edges.add(new Edge(Integer.parseInt(f[0]), Integer.parseInt(f[1]), RoadClass.of(f[2]),
                    f[3].equals("1"), Integer.parseInt(f[4]), decodePolyline(f[5])));
        }
        if (edges.size() != edgeCount) {
            throw new IllegalStateException("Yol ağı dosyası eksik: %d kenar yerine %d".formatted(edgeCount,
                    edges.size()));
        }
        return new RoadNetwork(nodeCount, List.copyOf(edges), roadFactor);
    }

    /** "Encoded polyline" biçimi, 5 ondalık. */
    static List<GeoPoint> decodePolyline(String text) {
        List<GeoPoint> points = new ArrayList<>();
        int[] current = new int[2];
        int at = 0;
        while (at < text.length()) {
            for (int k = 0; k < 2; k++) {
                int value = 0;
                int shift = 0;
                int chunk;
                do {
                    chunk = text.charAt(at++) - 63;
                    value |= (chunk & 0x1f) << shift;
                    shift += 5;
                } while (chunk >= 0x20);
                current[k] += (value & 1) != 0 ? ~(value >> 1) : value >> 1;
            }
            points.add(new GeoPoint(current[0] / 1e5, current[1] / 1e5));
        }
        return List.copyOf(points);
    }

    // ------------------------------------------------------------------ sorgular

    @Override
    public long roadMeters(GeoPoint from, GeoPoint to) {
        Snap a = snap(from);
        Snap b = snap(to);
        if (from.equals(to) || a == null || b == null) {
            return fallback.roadMeters(from, to);
        }
        return meters(from, a, to, b, search(a, List.of(b)).arrival(b));
    }

    @Override
    public long[][] matrix(List<GeoPoint> points) {
        List<Snap> snaps = points.stream().map(this::snap).toList();
        List<Snap> targets = snaps.stream().filter(s -> s != null).toList();
        int n = points.size();
        long[][] matrix = new long[n][n];
        // Satırlar birbirinden bağımsızdır; paralel hesap sonucu değiştirmez.
        IntStream.range(0, n).parallel().forEach(i -> {
            GeoPoint from = points.get(i);
            Snap a = snaps.get(i);
            Search search = a == null ? null : search(a, targets);
            for (int j = 0; j < n; j++) {
                GeoPoint to = points.get(j);
                Snap b = snaps.get(j);
                matrix[i][j] = from.equals(to) || a == null || b == null
                        ? fallback.roadMeters(from, to)
                        : meters(from, a, to, b, search.arrival(b));
            }
        });
        return matrix;
    }

    @Override
    public List<GeoPoint> path(GeoPoint from, GeoPoint to) {
        Snap a = snap(from);
        Snap b = snap(to);
        if (from.equals(to) || a == null || b == null) {
            return fallback.path(from, to);
        }
        Search search = search(a, List.of(b));
        Arrival arrival = search.arrival(b);
        if (directMeters(from, a, to, b) < networkMeters(a, b, arrival)) {
            return fallback.path(from, to);
        }
        List<GeoPoint> line = new ArrayList<>();
        line.add(from);
        append(line, a.at);
        if (arrival.node < 0) {
            append(line, a.edge, a.alongM, b.alongM);
        } else {
            search.appendPathTo(line, arrival.node);
            Edge last = edges.get(b.edge);
            append(line, b.edge, arrival.node == last.from ? 0 : last.meters, b.alongM);
        }
        append(line, b.at);
        append(line, to);
        return List.copyOf(line);
    }

    private long meters(GeoPoint from, Snap a, GeoPoint to, Snap b, Arrival arrival) {
        return Math.round(Math.min(networkMeters(a, b, arrival), directMeters(from, a, to, b)));
    }

    private double networkMeters(Snap a, Snap b, Arrival arrival) {
        return arrival.meters + (a.accessM + b.accessM) * fallback.roadFactor();
    }

    /**
     * Ana yola çıkmadan, mahalle içinden gitmek: iki nokta birbirine, yola olan uzaklıklarının toplamından yakınsa
     * mümkün sayılır.
     */
    private double directMeters(GeoPoint from, Snap a, GeoPoint to, Snap b) {
        double straight = DistanceCalculator.haversineMeters(from, to);
        return straight <= a.accessM + b.accessM ? straight * fallback.roadFactor() : Double.POSITIVE_INFINITY;
    }

    // ------------------------------------------------------------------ en yakın yol


    private static long cell(int row, int column) {
        return ((long) row << 32) ^ (column & 0xffffffffL);
    }

    private static Map<Long, int[]> buildGrid(List<Edge> edges) {
        Map<Long, List<Integer>> cells = new HashMap<>();
        for (int e = 0; e < edges.size(); e++) {
            Edge edge = edges.get(e);
            if (edge.roadClass == RoadClass.MOTORWAY) {
                continue;
            }
            Set<Long> touched = new LinkedHashSet<>();
            for (int i = 1; i < edge.line.size(); i++) {
                GeoPoint p = edge.line.get(i - 1);
                GeoPoint q = edge.line.get(i);
                int lastRow = (int) Math.floor(Math.max(p.lat(), q.lat()) / CELL_DEG);
                int lastColumn = (int) Math.floor(Math.max(p.lon(), q.lon()) / CELL_DEG);
                for (int row = (int) Math.floor(Math.min(p.lat(), q.lat()) / CELL_DEG); row <= lastRow; row++) {
                    for (int col = (int) Math.floor(Math.min(p.lon(), q.lon()) / CELL_DEG); col <= lastColumn; col++) {
                        touched.add(cell(row, col));
                    }
                }
            }
            for (long cell : touched) {
                cells.computeIfAbsent(cell, k -> new ArrayList<>()).add(e);
            }
        }
        Map<Long, int[]> result = new HashMap<>();
        cells.forEach((cell, list) -> result.put(cell, list.stream().mapToInt(Integer::intValue).toArray()));
        return result;
    }

    /** En yakın yol noktası; {@link #MAX_ACCESS_M} içinde yol yoksa {@code null}. Hücreler halka halka taranır. */
    private Snap snap(GeoPoint point) {
        int row = (int) Math.floor(point.lat() / CELL_DEG);
        int column = (int) Math.floor(point.lon() / CELL_DEG);
        Snap best = null;
        for (int ring = 0; ring * CELL_MIN_M < (best == null ? MAX_ACCESS_M : best.accessM) + CELL_MIN_M; ring++) {
            for (int r = row - ring; r <= row + ring; r++) {
                boolean border = r == row - ring || r == row + ring;
                for (int c = column - ring; c <= column + ring; c += border ? 1 : 2 * ring) {
                    for (int e : grid.getOrDefault(cell(r, c), new int[0])) {
                        Snap candidate = project(point, e);
                        if (best == null || candidate.accessM < best.accessM
                                || candidate.accessM == best.accessM && candidate.edge < best.edge) {
                            best = candidate;
                        }
                    }
                }
            }
        }
        return best == null || best.accessM > MAX_ACCESS_M ? null : best;
    }

    /** Noktanın kenar çizgisindeki izdüşümü (kısa mesafede düzlem yaklaşımı yeterlidir). */
    private Snap project(GeoPoint point, int e) {
        Edge edge = edges.get(e);
        double lonScale = Math.cos(Math.toRadians(point.lat()));
        double bestSquared = Double.POSITIVE_INFINITY;
        int bestSegment = 0;
        double bestShare = 0;
        for (int i = 1; i < edge.line.size(); i++) {
            double x1 = (edge.line.get(i - 1).lon() - point.lon()) * lonScale;
            double y1 = edge.line.get(i - 1).lat() - point.lat();
            double dx = (edge.line.get(i).lon() - point.lon()) * lonScale - x1;
            double dy = edge.line.get(i).lat() - point.lat() - y1;
            double squared = dx * dx + dy * dy;
            double share = squared == 0 ? 0 : Math.clamp(-(x1 * dx + y1 * dy) / squared, 0.0, 1.0);
            double distance = Math.pow(x1 + share * dx, 2) + Math.pow(y1 + share * dy, 2);
            if (distance < bestSquared) {
                bestSquared = distance;
                bestSegment = i;
                bestShare = share;
            }
        }
        GeoPoint p = edge.line.get(bestSegment - 1);
        GeoPoint q = edge.line.get(bestSegment);
        GeoPoint at = new GeoPoint(p.lat() + bestShare * (q.lat() - p.lat()), p.lon() + bestShare * (q.lon() - p.lon()));
        double[] positions = edge.positions();
        double along = positions[bestSegment - 1]
                + bestShare * (positions[bestSegment] - positions[bestSegment - 1]);
        return new Snap(e, along, at, DistanceCalculator.haversineMeters(point, at));
    }

    // ------------------------------------------------------------------ Dijkstra

    private Search search(Snap source, List<Snap> targets) {
        return new Search(source).run(targets);
    }

    private final class Search {
        final Snap source;
        final long[] millis = new long[nodeCount];
        final double[] meters = new double[nodeCount];
        final int[] via = new int[nodeCount];
        final BitSet settled = new BitSet(nodeCount);
        /** Süre (üst 32 bit) ve düğüm (alt 32 bit): eşit sürede küçük numaralı düğüm önce işlenir. */
        final PriorityQueue<Long> queue = new PriorityQueue<>();

        Search(Snap source) {
            this.source = source;
            Arrays.fill(millis, Long.MAX_VALUE);
            Arrays.fill(via, NONE);
            Edge edge = edges.get(source.edge);
            relax(edge.to, edge.millis(edge.meters - source.alongM), edge.meters - source.alongM, START);
            if (!edge.oneway) {
                relax(edge.from, edge.millis(source.alongM), source.alongM, START);
            }
        }

        private void relax(int node, long time, double distance, int arc) {
            if (time < millis[node]) {
                millis[node] = time;
                meters[node] = distance;
                via[node] = arc;
                queue.add(time << 32 | node);
            }
        }

        /** Hedef kenarların iki ucu da kesinleşince durur. */
        Search run(List<Snap> targets) {
            BitSet wanted = new BitSet(nodeCount);
            for (Snap target : targets) {
                wanted.set(edges.get(target.edge).from);
                wanted.set(edges.get(target.edge).to);
            }
            int remaining = wanted.cardinality();
            while (remaining > 0 && !queue.isEmpty()) {
                int node = queue.remove().intValue();
                if (settled.get(node)) {
                    continue;
                }
                settled.set(node);
                if (wanted.get(node)) {
                    remaining--;
                }
                for (int i = firstArc[node]; i < firstArc[node + 1]; i++) {
                    int arc = arcs[i];
                    Edge edge = edges.get(arc >= 0 ? arc : ~arc);
                    relax(arc >= 0 ? edge.to : edge.from, millis[node] + edge.millis(edge.meters),
                            meters[node] + edge.meters, arc);
                }
            }
            if (remaining > 0) {
                throw new IllegalStateException("Yol ağı bağlantısız: " + remaining + " kavşağa ulaşılamadı.");
            }
            return this;
        }

        Arrival arrival(Snap target) {
            Edge edge = edges.get(target.edge);
            double rest = edge.meters - target.alongM;
            Arrival best = new Arrival(millis[edge.from] + edge.millis(target.alongM),
                    meters[edge.from] + target.alongM, edge.from);
            if (!edge.oneway && millis[edge.to] + edge.millis(rest) < best.millis) {
                best = new Arrival(millis[edge.to] + edge.millis(rest), meters[edge.to] + rest, edge.to);
            }
            if (target.edge == source.edge && (!edge.oneway || target.alongM >= source.alongM)) {
                double between = Math.abs(target.alongM - source.alongM);
                if (edge.millis(between) <= best.millis) {
                    best = new Arrival(edge.millis(between), between, -1);
                }
            }
            return best;
        }

        /** Başlangıçtan kavşağa kadar olan çizgi: önce kollar geriye doğru toplanır, sonra ileri doğru çizilir. */
        void appendPathTo(List<GeoPoint> line, int target) {
            List<Integer> route = new ArrayList<>();
            int node = target;
            while (via[node] != START) {
                int arc = via[node];
                route.add(arc);
                node = arc >= 0 ? edges.get(arc).from : edges.get(~arc).to;
            }
            Edge first = edges.get(source.edge);
            append(line, source.edge, source.alongM, node == first.to ? first.meters : 0);
            Collections.reverse(route);
            for (int arc : route) {
                Edge edge = edges.get(arc >= 0 ? arc : ~arc);
                append(line, arc >= 0 ? arc : ~arc, arc >= 0 ? 0 : edge.meters, arc >= 0 ? edge.meters : 0);
            }
        }
    }

    // ------------------------------------------------------------------ çizgi

    /** Kenarın {@code startM} ile {@code endM} arasında kalan köşelerini gidiş yönünde ekler. */
    private void append(List<GeoPoint> line, int e, double startM, double endM) {
        Edge edge = edges.get(e);
        double[] positions = edge.positions();
        boolean forward = startM <= endM;
        for (int k = 0; k < positions.length; k++) {
            int i = forward ? k : positions.length - 1 - k;
            if (positions[i] >= Math.min(startM, endM) && positions[i] <= Math.max(startM, endM)) {
                append(line, edge.line.get(i));
            }
        }
    }

    private static void append(List<GeoPoint> line, GeoPoint point) {
        if (!line.getLast().equals(point)) {
            line.add(point);
        }
    }
}
