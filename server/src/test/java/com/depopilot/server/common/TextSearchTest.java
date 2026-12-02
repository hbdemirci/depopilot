package com.depopilot.server.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextSearchTest {

    @Test
    void foldsTurkishCharactersToAsciiLowercase() {
        assertThat(TextSearch.fold("KULAKLIK")).isEqualTo("kulaklik");
        assertThat(TextSearch.fold("kulaklık")).isEqualTo("kulaklik");
        assertThat(TextSearch.fold("İZMİR")).isEqualTo("izmir");
        assertThat(TextSearch.fold(" Şehzadeler Gölmarmara Çeşme Ödemiş Üsküdar ")).isEqualTo(
                "sehzadeler golmarmara cesme odemis uskudar");
    }

    @Test
    void containsPatternEscapesLikeWildcards() {
        assertThat(TextSearch.containsPattern("50%_indirim")).isEqualTo("%50\\%\\_indirim%");
    }
}
