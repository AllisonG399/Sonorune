package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NameKeyTest {

    @Test
    void ignoresLetterCase() {
        // Seen in real data: parsed "Bad At Love" vs processed "Bad at Love".
        assertThat(NameKey.of("Bad At Love")).isEqualTo(NameKey.of("Bad at Love"));
    }

    @Test
    void ignoresSurroundingWhitespace() {
        assertThat(NameKey.of("  Halsey  ")).isEqualTo(NameKey.of("Halsey"));
    }

    @Test
    void collapsesRepeatedInnerWhitespace() {
        assertThat(NameKey.of("NF  &   mgk")).isEqualTo(NameKey.of("NF & mgk"));
    }

    @Test
    void treatsComposedAndDecomposedAccentsAsEqual() {
        String composed = "ADÉLA"; // É as one character
        String decomposed = "ADÉLA"; // E followed by a combining acute accent

        assertThat(composed).isNotEqualTo(decomposed); // different strings...
        assertThat(NameKey.of(composed)).isEqualTo(NameKey.of(decomposed)); // ...same key
    }

    @Test
    void keepsDifferentNamesDifferent() {
        assertThat(NameKey.of("Bad at Love")).isNotEqualTo(NameKey.of("Bad Love"));
    }

    @Test
    void exposesTheNormalizedValue() {
        assertThat(NameKey.of("  The  Marshall Mathers LP2 ").value())
                .isEqualTo("the marshall mathers lp2");
    }

    @Test
    void constructorNormalizesToo() {
        assertThat(new NameKey("HALSEY")).isEqualTo(NameKey.of("halsey"));
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> NameKey.of(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("null");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t", "\n"})
    void rejectsBlank(String blank) {
        assertThatThrownBy(() -> NameKey.of(blank))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
    }
}
