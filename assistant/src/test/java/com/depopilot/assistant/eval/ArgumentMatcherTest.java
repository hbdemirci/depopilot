package com.depopilot.assistant.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ArgumentMatcherTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    private final JsonMapper json = JsonMapper.builder().build();
    private final ArgumentMatcher matcher = new ArgumentMatcher(TODAY);

    @Test
    void emptyExpectationMatchesAnything() {
        assertThat(matches("{}", "{\"status\":\"AVAILABLE\"}")).isTrue();
        assertThat(matcher.matches(json.readTree("{}"), null)).isTrue();
    }

    @Test
    void textIgnoresTurkishCharactersCaseAndPunctuation() {
        assertThat(matches("{\"city\":\"İzmir\"}", "{\"city\":\"izmir\"}")).isTrue();
        assertThat(matches("{\"city\":\"Aydın\"}", "{\"city\":\"AYDIN\"}")).isTrue();
        assertThat(matches("{\"district\":\"Karşıyaka\"}", "{\"district\":\"Karsiyaka\",\"city\":\"İzmir\"}"))
                .isTrue();
        assertThat(matches("{\"sku\":\"ELK-1006\"}", "{\"sku\":\"elk 1006\"}")).isTrue();
        assertThat(matches("{\"status\":\"NEW\"}", "{\"status\":\"new\"}")).isTrue();
        assertThat(matches("{\"city\":\"İzmir\"}", "{\"city\":\"Manisa\"}")).isFalse();
        assertThat(matches("{\"city\":\"İzmir\"}", "{\"district\":\"İzmir\"}")).isFalse();
        assertThat(matches("{\"city\":\"İzmir\"}", "{\"city\":null}")).isFalse();
    }

    @Test
    void queryOnlyNeedsToContainTheExpectedWords() {
        assertThat(matches("{\"query\":\"kulaklık\"}", "{\"query\":\"Kablosuz Kulaklık\"}")).isTrue();
        assertThat(matches("{\"query\":\"hoparlör\"}", "{\"query\":\"bluetooh hoparlor\"}")).isTrue();
        assertThat(matches("{\"query\":\"ELK-1006\"}", "{\"query\":\"ELK1006\"}")).isTrue();
        assertThat(matches("{\"query\":\"kulaklık\"}", "{\"query\":\"hoparlör\"}")).isFalse();
    }

    @Test
    void orderNumbersCompareByDigits() {
        assertThat(matches("{\"orderNo\":\"SP-10423\"}", "{\"orderNo\":\"10423\"}")).isTrue();
        assertThat(matches("{\"orderNo\":\"SP-10423\"}", "{\"orderNo\":\"sp10423\"}")).isTrue();
        assertThat(matches("{\"orderNo\":\"SP-10423\"}", "{\"orderNo\":10423}")).isTrue();
        assertThat(matches("{\"orderNo\":\"SP-10423\"}", "{\"orderNo\":\"SP-10424\"}")).isFalse();
    }

    @Test
    void relativeAndIsoDatesAreEquivalent() {
        assertThat(matches("{\"deliveryDate\":\"yarın\"}", "{\"deliveryDate\":\"yarin\"}")).isTrue();
        assertThat(matches("{\"deliveryDate\":\"yarın\"}", "{\"deliveryDate\":\"2026-12-04\"}")).isTrue();
        assertThat(matches("{\"dueDate\":\"bugün\"}", "{\"dueDate\":\"2026-12-03\"}")).isTrue();
        assertThat(matches("{\"dueDate\":\"bugün\"}", "{\"dueDate\":\"today\"}")).isTrue();
        assertThat(matches("{\"deliveryDate\":\"yarın\"}", "{\"deliveryDate\":\"bugün\"}")).isFalse();
        assertThat(matches("{\"deliveryDate\":\"yarın\"}", "{\"deliveryDate\":\"2026-12-05\"}")).isFalse();
        assertThat(matches("{\"deliveryDate\":\"yarın\"}", "{\"deliveryDate\":\"sonra\"}")).isFalse();
    }

    @Test
    void numbersCompareNumerically() {
        assertThat(matches("{\"delta\":-4}", "{\"delta\":-4.0}")).isTrue();
        assertThat(matches("{\"taskId\":15}", "{\"taskId\":\"15\"}")).isTrue();
        assertThat(matches("{\"delta\":-4}", "{\"delta\":4}")).isFalse();
        assertThat(matches("{\"planId\":12}", "{\"planId\":\"on iki\"}")).isFalse();
    }

    @Test
    void arraysAreUnorderedSubsetsAndScalarsCountAsSingleItems() {
        assertThat(matches("{\"cities\":[\"İzmir\",\"Manisa\"]}", "{\"cities\":[\"manisa\",\"izmir\"]}")).isTrue();
        assertThat(matches("{\"cities\":[\"İzmir\"]}", "{\"cities\":\"İzmir\"}")).isTrue();
        assertThat(matches("{\"cities\":[\"İzmir\",\"Manisa\"]}", "{\"cities\":[\"İzmir\"]}")).isFalse();
    }

    @Test
    void invalidOrMissingArgumentsDoNotMatchARealExpectation() {
        assertThat(matcher.matches(json.readTree("{\"planId\":12}"), null)).isFalse();
        assertThat(matches("{\"planId\":12}", "[12]")).isFalse();
        assertThatThrownBy(() -> matcher.matches(json.readTree("[1]"), json.readTree("{}")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private boolean matches(String expected, String actual) {
        JsonNode actualNode = json.readTree(actual);
        return matcher.matches(json.readTree(expected), actualNode);
    }
}
