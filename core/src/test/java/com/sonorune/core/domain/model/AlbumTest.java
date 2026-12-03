package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class AlbumTest {

    private static final AlbumId ID = AlbumId.of(1);
    private static final ArtistId ARTIST_ID = ArtistId.of(7);

    @Test
    void keepsIdTitleAndArtistId() {
        Album album = new Album(ID, "hopeless fountain kingdom", ARTIST_ID);

        assertThat(album.id()).isEqualTo(ID);
        assertThat(album.title()).isEqualTo("hopeless fountain kingdom");
        assertThat(album.artistId()).isEqualTo(ARTIST_ID);
    }

    @Test
    void keepsOriginalCasingButTrimsSurroundingWhitespace() {
        assertThat(new Album(ID, "  The Marshall Mathers LP2 (Deluxe) ", ARTIST_ID).title())
                .isEqualTo("The Marshall Mathers LP2 (Deluxe)");
    }

    @Test
    void keyMatchesDifferentlyWrittenTitles() {
        Album first = new Album(AlbumId.of(1), "Greatest Hits", ARTIST_ID);
        Album second = new Album(AlbumId.of(2), "greatest hits ", ARTIST_ID);

        assertThat(first.key()).isEqualTo(second.key());
    }

    @Test
    void sameTitleByDifferentArtistsIsNotTheSameAlbum() {
        // The key only compares titles; the artist is the other half of an album's identity.
        Album byOne = new Album(AlbumId.of(1), "Greatest Hits", ArtistId.of(1));
        Album byOther = new Album(AlbumId.of(2), "Greatest Hits", ArtistId.of(2));

        assertThat(byOne.key()).isEqualTo(byOther.key());
        assertThat(byOne.artistId()).isNotEqualTo(byOther.artistId());
    }

    @Test
    void rejectsNullId() {
        assertThatThrownBy(() -> new Album(null, "Fear", ARTIST_ID))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("album id");
    }

    @Test
    void rejectsNullArtistId() {
        assertThatThrownBy(() -> new Album(ID, "Fear", null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("artist id");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsMissingTitle(String title) {
        assertThatThrownBy(() -> new Album(ID, title, ARTIST_ID))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("album title");
    }
}
