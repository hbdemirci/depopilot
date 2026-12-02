package com.depopilot.server.optimization.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

class DistanceCalculatorTest {

    private final DistanceCalculator calculator = new DistanceCalculator(DistanceCalculator.DEFAULT_ROAD_FACTOR);

    @Test
    void oneDegreeOfLongitudeOnTheEquatorIsAbout111Km() {
        double meters = DistanceCalculator.haversineMeters(new GeoPoint(0, 0), new GeoPoint(0, 1));
        assertThat(meters).isCloseTo(111_195, within(1.0));
        assertThat(calculator.roadMeters(new GeoPoint(0, 0), new GeoPoint(0, 1)))
                .isEqualTo(Math.round(meters * 1.3));
    }

    @Test
    void depotToKonakIsAboutThirtyThreeRoadKilometres() {
        GeoPoint depot = new GeoPoint(38.43, 27.42);
        GeoPoint konak = new GeoPoint(38.4189, 27.1287);
        assertThat(DistanceCalculator.haversineMeters(depot, konak)).isCloseTo(25_420, within(100.0));
        assertThat(calculator.roadMeters(depot, konak)).isCloseTo(33_050L, within(150L));
    }

    @Test
    void matrixIsSymmetricWithZeroDiagonal() {
        List<GeoPoint> points = List.of(new GeoPoint(38.43, 27.42), new GeoPoint(38.46, 27.11),
                new GeoPoint(38.62, 27.43), new GeoPoint(37.84, 27.84));
        long[][] m = calculator.matrix(points);
        for (int i = 0; i < points.size(); i++) {
            assertThat(m[i][i]).isZero();
            for (int j = 0; j < points.size(); j++) {
                assertThat(m[i][j]).isEqualTo(m[j][i]);
                if (i != j) {
                    assertThat(m[i][j]).isEqualTo(calculator.roadMeters(points.get(i), points.get(j))).isPositive();
                }
            }
        }
    }

    @Test
    void rejectsInvalidInput() {
        assertThatThrownBy(() -> new GeoPoint(91, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DistanceCalculator(0.9)).isInstanceOf(IllegalArgumentException.class);
    }
}
