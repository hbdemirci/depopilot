package com.depopilot.server.warehouse;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ShelfCodeTest {

    @ParameterizedTest
    @CsvSource({"B-07,B-07", "b 7,B-07", "B07,B-07", "B-07-2,B-07-2", "b-07 rafı,B-07", "I-11-3,I-11-3",
            "B-07 rafında,B-07"})
    void parsesShelfAddresses(String text, String code) {
        assertThat(ShelfCode.parse(text)).map(ShelfCode::code).contains(code);
    }

    @ParameterizedTest
    @ValueSource(strings = {"kulaklık", "ELK-1006", "A4", "A4 kağıt", "K-07", "B-07-2 kulaklık", "SP-10423"})
    void leavesProductQueriesAlone(String text) {
        assertThat(ShelfCode.parse(text)).isEmpty();
    }
}
