package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ArtistTest {

    private static final ArtistId ID = ArtistId.of(1);

    @Test
    void keepsIdAndName() {
        Artist artist = new Artist(ID, "Halsey");

        assertThat(artist.id()).isEqualTo(ID);
        assertThat(artist.name()).isEqualTo("Halsey");
    }

    @Test
    void keepsTheCreditStringWhole() {
        // Multiple performers are one credit string, never split.
        assertThat(new Artist(ID, "NF & mgk").name()).isEqualTo("NF & mgk");
    }

    @Test
    void keepsOriginalCasingButTrimsSurroundingWhitespace() {
        assertThat(new Artist(ID, "  ADÉLA ").name()).isEqualTo("ADÉLA");
    }

    @Test
    void keyMatchesDifferentlyWrittenNames() {
        Artist first = new Artist(ArtistId.of(1), "Halsey");
        Artist second = new Artist(ArtistId.of(2), "HALSEY ");

        assertThat(first.key()).isEqualTo(second.key());
        assertThat(first).isNotEqualTo(second); // different rows; only the keys match
    }

    @Test
    void rejectsNullId() {
        assertThatThrownBy(() -> new Artist(null, "Halsey"))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("artist id");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsMissingName(String name) {
        assertThatThrownBy(() -> new Artist(ID, name))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("artist name");
    }
}
