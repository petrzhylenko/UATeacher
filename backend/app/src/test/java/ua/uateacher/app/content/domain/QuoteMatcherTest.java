package ua.uateacher.app.content.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QuoteMatcherTest {
    @Test
    void normalizesApostrophesDashesQuotesHyphenationAndSpaces() {
        String page = "Запам’ятай!  Слово «м'ята» пишемо з апостро-\nфом — завжди.";
        assertThat(QuoteMatcher.contains(page, "Запам'ятай! Слово \"мʼята\" пишемо з апострофом - завжди"))
                .isTrue();
        assertThat(QuoteMatcher.contains(page, "запам'ятай! слово"))
                .as("case-insensitive fallback")
                .isTrue();
        assertThat(QuoteMatcher.contains(page, "пишемо без апострофа")).isFalse();
        assertThat(QuoteMatcher.contains(page, "  ")).as("blank never matches").isFalse();
    }
}
