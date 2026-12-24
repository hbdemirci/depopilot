package com.depopilot.server.optimization.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.depopilot.server.simulator.seed.SeedCatalog;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Küçük, elle kurulmuş ağlarda kurallar; gömülü Ege ağında gerçek mesafeler. */
class RoadNetworkTest {

    private static final GeoPoint DEPOT = new GeoPoint(38.43, 27.42);
    private static RoadNetwork aegean;

    @BeforeAll
    static void readEmbeddedNetwork() throws IOException {
        aegean = embedded();
    }

    static RoadNetwork embedded() throws IOException {
        try (InputStream file = RoadNetworkTest.class.getResourceAsStream("/roads/ege.txt.gz")) {
            return RoadNetwork.read(file, DistanceCalculator.DEFAULT_ROAD_FACTOR);
        }
    }

    // ------------------------------------------------------------------ kurallar

    private static final GeoPoint A = new GeoPoint(38.00, 27.00);
    private static final GeoPoint B = new GeoPoint(38.00, 27.10);
    private static final GeoPoint C = new GeoPoint(38.10, 27.10);
    private static final GeoPoint D = new GeoPoint(38.10, 27.00);

    @Test
    void followsTheRoadInsteadOfTheStraightLine() {
        // A–B–C yolu var, A–C arasında doğrudan yol yok.
        RoadNetwork network = network(3, edge(0, 1, "S", false, 8_800, A, B), edge(1, 2, "S", false, 11_100, B, C));
        assertThat(network.roadMeters(A, C)).isEqualTo(19_900);
        assertThat(network.path(A, C)).containsExactly(A, B, C);
        assertThat(network.path(C, A)).containsExactly(C, B, A);
    }

    @Test
    void oneWayRoadsMakeTheWayBackLonger() {
        RoadNetwork network = network(4, edge(0, 1, "S", true, 8_800, A, B), edge(1, 2, "S", false, 11_100, B, C),
                edge(2, 3, "S", false, 8_700, C, D), edge(3, 0, "S", false, 11_100, D, A));
        assertThat(network.roadMeters(A, B)).isEqualTo(8_800);
        assertThat(network.roadMeters(B, A)).isEqualTo(30_900);
        assertThat(network.path(B, A)).containsExactly(B, C, D, A);
    }

    @Test
    void prefersTheFasterRoadOverTheShorterOne() {
        // A–B: 8,8 km ilçe yolu (35 km/sa, ~15 dk) ya da D–C üzerinden 14 km devlet yolu (70 km/sa, 12 dk).
        RoadNetwork network = network(4, edge(0, 1, "U", false, 8_800, A, B), edge(0, 3, "T", false, 3_000, A, D),
                edge(3, 2, "T", false, 8_000, D, C), edge(2, 1, "T", false, 3_000, C, B));
        assertThat(network.path(A, B)).containsExactly(A, D, C, B);
        assertThat(network.roadMeters(A, B)).isEqualTo(14_000);
    }

    @Test
    void joinsTheRoadAtTheNearestPointAndAddsTheAccessDistance() {
        RoadNetwork network = network(2, edge(0, 1, "S", false, 8_779, A, B));
        GeoPoint nearMiddle = new GeoPoint(38.01, 27.05); // yolun ortasının ~1,1 km kuzeyi
        double access = DistanceCalculator.haversineMeters(nearMiddle, new GeoPoint(38.00, 27.05));
        assertThat(network.roadMeters(A, nearMiddle)).isCloseTo(Math.round(4_389 + access * 1.3), within(5L));
        assertThat(network.path(A, nearMiddle)).hasSize(3).first().isEqualTo(A);
        assertThat(network.path(A, nearMiddle)).last().isEqualTo(nearMiddle);
        // İki durak aynı kenarda: kavşağa gidip dönülmez.
        assertThat(network.roadMeters(new GeoPoint(38.0, 27.02), new GeoPoint(38.0, 27.04)))
                .isCloseTo(1_756L, within(5L));
    }

    @Test
    void neighboursOffTheMainRoadAreReachedDirectly() {
        RoadNetwork network = network(2, edge(0, 1, "S", false, 8_779, A, B));
        GeoPoint first = new GeoPoint(38.02, 27.05);
        GeoPoint second = new GeoPoint(38.02, 27.052);
        long straight = Math.round(DistanceCalculator.haversineMeters(first, second) * 1.3);
        assertThat(network.roadMeters(first, second)).isEqualTo(straight);
        assertThat(network.path(first, second)).containsExactly(first, second);
    }

    @Test
    void fallsBackToTheStraightLineEstimateOutsideTheNetwork() {
        RoadNetwork network = network(2, edge(0, 1, "S", false, 8_779, A, B));
        GeoPoint ankara = new GeoPoint(39.93, 32.86);
        assertThat(network.roadMeters(A, ankara)).isEqualTo(new DistanceCalculator(1.3).roadMeters(A, ankara));
        assertThat(network.path(A, ankara)).containsExactly(A, ankara);
        assertThat(network.matrix(List.of(A, ankara))[0][1]).isEqualTo(network.roadMeters(A, ankara));
    }

    @Test
    void motorwaysAreNotEnteredFromTheSide() {
        // Nokta otoyolun dibinde; ama ağa yalnızca 1,1 km ötedeki devlet yolundan girilir.
        GeoPoint north = new GeoPoint(38.01, 27.00);
        GeoPoint northEast = new GeoPoint(38.01, 27.10);
        RoadNetwork network = network(4, edge(0, 1, "M", false, 8_779, A, B), edge(2, 3, "T", false, 8_779, north,
                northEast), edge(0, 2, "T", false, 1_112, A, north), edge(1, 3, "T", false, 1_112, B, northEast));
        GeoPoint besideMotorway = new GeoPoint(38.0001, 27.05);
        assertThat(network.path(besideMotorway, northEast).get(1).lat()).isCloseTo(38.01, within(1e-6));
    }

    @Test
    void rejectsIncompleteFiles() {
        assertThatThrownBy(() -> RoadNetwork.parse(List.of("nodes\t2\tedges\t2", edge(0, 1, "S", false, 1, A, B)), 1.3))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("eksik");
    }

    // ------------------------------------------------------------------ gömülü ağ

    @Test
    void goesAroundTheBayInsteadOfAcrossIt() {
        GeoPoint karaburun = district("Karaburun");
        GeoPoint foca = district("Foça");
        assertThat(DistanceCalculator.haversineMeters(karaburun, foca)).isLessThan(22_000);
        assertThat(aegean.roadMeters(karaburun, foca)).isBetween(160_000L, 190_000L);
    }

    @Test
    void distancesFromTheDepotMatchRealRoads() {
        // Beklenen değerler bağımsız bir rota servisinden (OSRM, 2026-12-24) alındı; %5 pay bırakıldı.
        assertThat(aegean.roadMeters(DEPOT, district("Konak"))).isCloseTo(31_417L, within(1_570L));
        assertThat(aegean.roadMeters(DEPOT, district("Çeşme"))).isCloseTo(116_855L, within(5_840L));
        assertThat(aegean.roadMeters(DEPOT, district("Şehzadeler"))).isCloseTo(47_731L, within(2_390L));
        assertThat(aegean.roadMeters(DEPOT, district("Efeler"))).isCloseTo(102_404L, within(5_120L));
    }

    @Test
    void everyDistrictIsOnTheNetworkAndTheMatrixMatchesSingleQueries() {
        List<GeoPoint> points = new ArrayList<>(List.of(DEPOT));
        SeedCatalog.DISTRICTS.forEach(d -> points.add(new GeoPoint(d.lat(), d.lon())));
        long[][] matrix = aegean.matrix(points);
        for (int i = 0; i < points.size(); i++) {
            assertThat(matrix[i][i]).isZero();
            for (int j = 0; j < points.size(); j++) {
                // Yol, kuş uçuşundan kısa olamaz (sadeleştirme ve yuvarlama payı %1).
                assertThat((double) matrix[i][j])
                        .isGreaterThanOrEqualTo(DistanceCalculator.haversineMeters(points.get(i), points.get(j)) * 0.99);
            }
            int next = (i + 1) % points.size();
            assertThat(matrix[i][next]).isEqualTo(aegean.roadMeters(points.get(i), points.get(next)));
        }
        assertThat(aegean.matrix(points)).isDeepEqualTo(matrix);
    }

    @Test
    void theDrawnLineIsAsLongAsTheReportedDistance() {
        for (SeedCatalog.District d : SeedCatalog.DISTRICTS) {
            GeoPoint target = new GeoPoint(d.lat(), d.lon());
            List<GeoPoint> line = aegean.path(DEPOT, target);
            assertThat(line).first().isEqualTo(DEPOT);
            assertThat(line).last().isEqualTo(target);
            double drawn = 0;
            for (int i = 1; i < line.size(); i++) {
                drawn += DistanceCalculator.haversineMeters(line.get(i - 1), line.get(i));
            }
            // Çizgi sadeleştirilmiştir; mahalle içi parça katsayısız çizilir.
            long reported = aegean.roadMeters(DEPOT, target);
            assertThat(drawn).as(d.name()).isBetween(reported * 0.95 - 500, reported * 1.001);
        }
    }

    // ------------------------------------------------------------------ yardımcılar

    private static GeoPoint district(String name) {
        return SeedCatalog.DISTRICTS.stream().filter(d -> d.name().equals(name)).findFirst()
                .map(d -> new GeoPoint(d.lat(), d.lon())).orElseThrow();
    }

    private static RoadNetwork network(int nodes, String... edges) {
        List<String> lines = new ArrayList<>(List.of("nodes\t" + nodes + "\tedges\t" + edges.length));
        lines.addAll(List.of(edges));
        return RoadNetwork.parse(lines, DistanceCalculator.DEFAULT_ROAD_FACTOR);
    }

    private static String edge(int from, int to, String roadClass, boolean oneway, int meters, GeoPoint... line) {
        return String.join("\t", "" + from, "" + to, roadClass, oneway ? "1" : "0", "" + meters, encode(line));
    }

    /** {@link RoadNetwork#decodePolyline(String)} işleminin tersi (scripts/build-road-network.mjs ile aynı). */
    private static String encode(GeoPoint... line) {
        StringBuilder text = new StringBuilder();
        long[] previous = new long[2];
        for (GeoPoint point : line) {
            long[] current = {Math.round(point.lat() * 1e5), Math.round(point.lon() * 1e5)};
            for (int k = 0; k < 2; k++) {
                long delta = current[k] - previous[k];
                long value = delta < 0 ? ~(delta << 1) : delta << 1;
                while (value >= 0x20) {
                    text.append((char) ((0x20 | (value & 0x1f)) + 63));
                    value >>= 5;
                }
                text.append((char) (value + 63));
            }
            previous = current;
        }
        return text.toString();
    }
}
