package com.depopilot.server.optimization.picking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PickRouterTest {

    /** Varsayılan depo: koridorlar A–J (x = 0..27, 3 m arayla), raflar y = 1,2..24 m, arka koridor 25,2 m. */
    private static final PickingLayout LAYOUT = new PickingLayout(0, 25.2, 13.5);

    private final PickRouter router = new PickRouter(LAYOUT);

    @Test
    void sameAisleDistanceIsTheDifferenceAlongTheAisle() {
        assertThat(LAYOUT.distance(point(1, 'C', 3), point(2, 'C', 10))).isCloseTo(8.4, within(1e-9));
    }

    @Test
    void differentAislesGoAroundTheNearerEnd() {
        // Ön uçtan: 3 + (2,4 + 3,6) = 9; arkadan: 3 + (22,8 + 21,6) = 47,4
        assertThat(LAYOUT.distance(point(1, 'A', 2), point(2, 'B', 3))).isCloseTo(9.0, within(1e-9));
        // Ön uçtan: 3 + (24 + 22,8) = 49,8; arkadan: 3 + (1,2 + 2,4) = 6,6
        assertThat(LAYOUT.distance(point(1, 'A', 20), point(2, 'B', 19))).isCloseTo(6.6, within(1e-9));
        // İstasyon ön çapraz koridorda: |0 − 13,5| + 6
        assertThat(LAYOUT.distanceFromStation(point(1, 'A', 5))).isCloseTo(19.5, within(1e-9));
    }

    @Test
    void sShapeTraversesEachPickAisleFully() {
        List<PickPoint> picks = List.of(point(1, 'C', 5), point(2, 'A', 10), point(3, 'A', 2));

        PickRoute route = router.route(picks, PickRouteMethod.S_SHAPE);

        // İstasyon → A (13,5) + A boyunca (25,2) + arkadan C'ye (6) + C boyunca (25,2) + istasyona (7,5)
        assertThat(route.distanceM()).isEqualTo(77.4);
        assertThat(route.sequence()).containsExactly(3L, 2L, 1L);
    }

    @Test
    void sShapeReturnsFromTheLastAisleWhenAisleCountIsOdd() {
        List<PickPoint> picks = List.of(point(1, 'E', 8), point(2, 'E', 3));

        PickRoute route = router.route(picks, PickRouteMethod.S_SHAPE);

        // İstasyon → E (1,5) + en uzak kaleme gidip dönüş (2 × 9,6) + istasyona (1,5)
        assertThat(route.distanceM()).isEqualTo(22.2);
        assertThat(route.sequence()).containsExactly(2L, 1L);
    }

    @Test
    void nearestNeighborTwoOptFixesABadEntryOrder() {
        List<PickPoint> picks = List.of(point(1, 'E', 16), point(2, 'E', 4), point(3, 'E', 12), point(4, 'E', 8));

        Map<PickRouteMethod, PickRoute> routes = router.compare(picks);

        // Tek koridor: en uzak kaleme kadar gidip dönmek en kısa yoldur: 2 × 1,5 + 2 × 19,2
        assertThat(routes.get(PickRouteMethod.NEAREST_NEIGHBOR_2OPT).distanceM()).isEqualTo(41.4);
        // Giriş sırası: 20,7 + 14,4 + 9,6 + 4,8 + 11,1
        assertThat(routes.get(PickRouteMethod.ENTRY_ORDER).distanceM()).isEqualTo(60.6);
        assertThat(routes.get(PickRouteMethod.NEAREST_NEIGHBOR_2OPT).sequence()).containsExactly(2L, 4L, 3L, 1L);
    }

    @Test
    void everyMethodVisitsEveryPickOnceAndReportsItsWalkingDistance() {
        for (int scenario = 0; scenario < 50; scenario++) {
            List<PickPoint> picks = randomPicks(new Random(scenario), 1 + scenario % 40);
            Map<Long, PickPoint> byId = new HashMap<>();
            picks.forEach(p -> byId.put(p.id(), p));

            Map<PickRouteMethod, PickRoute> routes = router.compare(picks);

            routes.values().forEach(route -> assertThat(route.sequence()).as(route.method().name())
                    .containsExactlyInAnyOrderElementsOf(byId.keySet()));
            for (PickRouteMethod method : List.of(PickRouteMethod.ENTRY_ORDER, PickRouteMethod.NEAREST_NEIGHBOR_2OPT)) {
                PickRoute route = routes.get(method);
                List<PickPoint> ordered = route.sequence().stream().map(byId::get).toList();
                assertThat(route.distanceM()).isCloseTo(router.tourDistance(ordered), within(0.01));
            }
            // S-shape her koridoru boydan geçtiği için koridor duyarlı tur mesafesinden kısa olamaz
            List<PickPoint> sOrdered = routes.get(PickRouteMethod.S_SHAPE).sequence().stream().map(byId::get).toList();
            assertThat(routes.get(PickRouteMethod.S_SHAPE).distanceM())
                    .isGreaterThanOrEqualTo(router.tourDistance(sOrdered) - 0.01);
        }
    }

    @Test
    void optimizedRouteIsShorterThanEntryOrderOnRealisticPickLists() {
        for (int scenario = 0; scenario < 20; scenario++) {
            List<PickPoint> picks = randomPicks(new Random(500 + scenario), 15);
            Map<PickRouteMethod, PickRoute> routes = router.compare(picks);
            assertThat(routes.get(PickRouteMethod.NEAREST_NEIGHBOR_2OPT).distanceM())
                    .isLessThan(routes.get(PickRouteMethod.ENTRY_ORDER).distanceM());
        }
    }

    @Test
    void sameInputGivesTheSameRoute() {
        List<PickPoint> picks = randomPicks(new Random(9), 25);
        assertThat(router.compare(picks)).isEqualTo(router.compare(randomPicks(new Random(9), 25)));
    }

    @Test
    void emptyPickListHasZeroDistance() {
        router.compare(List.of()).values().forEach(route -> {
            assertThat(route.sequence()).isEmpty();
            assertThat(route.distanceM()).isZero();
        });
    }

    private static List<PickPoint> randomPicks(Random random, int count) {
        List<PickPoint> picks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            picks.add(point(i + 1, (char) ('A' + random.nextInt(10)), 1 + random.nextInt(20)));
        }
        return picks;
    }

    /** Varsayılan yerleşimdeki raf: koridor harfi ve raf numarası (seviye mesafeyi etkilemez). */
    private static PickPoint point(long id, char aisle, int bay) {
        int index = aisle - 'A';
        return new PickPoint(id, index, index * 3.0, bay * 1.2);
    }
}
