package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class TrackTest {

    private static final TrackId ID = TrackId.of(1);
    private static final ArtistId ARTIST_ID = ArtistId.of(2);
    private static final AlbumId LP2 = AlbumId.of(3);
    private static final AlbumId LP2_DELUXE = AlbumId.of(4);
    private static final URI ARTWORK =
            URI.create("https://yt3.googleusercontent.com/example=w544-h544-l90-rj");

    @Test
    void keepsAllFields() {
        Track track =
                new Track(
                        ID,
                        "The Monster",
                        ARTIST_ID,
                        Optional.of(LP2),
                        Optional.of(Duration.ofSeconds(250)),
                        Optional.of(ARTWORK));

        assertThat(track.id()).isEqualTo(ID);
        assertThat(track.title()).isEqualTo("The Monster");
        assertThat(track.artistId()).isEqualTo(ARTIST_ID);
        assertThat(track.albumId()).contains(LP2);
        assertThat(track.duration()).contains(Duration.ofSeconds(250));
        assertThat(track.artworkUrl()).contains(ARTWORK);
    }

    @Test
    void ofCreatesATrackWithNothingOptionalKnown() {
        Track track = Track.of(ID, "The Fool", ARTIST_ID);

        assertThat(track.albumId()).isEmpty();
        assertThat(track.duration()).isEmpty();
        assertThat(track.artworkUrl()).isEmpty();
    }

    @Test
    void keepsOriginalCasingButTrimsSurroundingWhitespace() {
        assertThat(Track.of(ID, " Bad At Love  ", ARTIST_ID).title()).isEqualTo("Bad At Love");
    }

    @Test
    void keyMatchesDifferentlyWrittenTitles() {
        // Seen in real data: parsed "Bad At Love" vs processed "Bad at Love".
        assertThat(Track.of(ID, "Bad At Love", ARTIST_ID).key())
                .isEqualTo(Track.of(ID, "Bad at Love", ARTIST_ID).key());
    }

    // --- "first non-empty album wins" ---

    @Test
    void withAlbumIfAbsentSetsTheFirstAlbum() {
        Track withoutAlbum = Track.of(ID, "The Monster", ARTIST_ID);

        Track withAlbum = withoutAlbum.withAlbumIfAbsent(LP2_DELUXE);

        assertThat(withAlbum.albumId()).contains(LP2_DELUXE);
        assertThat(withAlbum.title()).isEqualTo("The Monster"); // everything else is kept
        assertThat(withoutAlbum.albumId()).isEmpty(); // the original is unchanged (immutable)
    }

    @Test
    void withAlbumIfAbsentKeepsAnAlbumThatIsAlreadyKnown() {
        Track first = Track.of(ID, "The Monster", ARTIST_ID).withAlbumIfAbsent(LP2_DELUXE);

        Track later = first.withAlbumIfAbsent(LP2);

        assertThat(later.albumId()).contains(LP2_DELUXE);
        assertThat(later).isSameAs(first); // nothing changed, so no new object
    }

    @Test
    void withDurationIfAbsentSetsOnlyTheFirstDuration() {
        Track withoutDuration = Track.of(ID, "The Fool", ARTIST_ID);

        Track first = withoutDuration.withDurationIfAbsent(Duration.ofSeconds(200));
        Track later = first.withDurationIfAbsent(Duration.ofSeconds(999));

        assertThat(first.duration()).contains(Duration.ofSeconds(200));
        assertThat(later).isSameAs(first);
        assertThat(withoutDuration.duration()).isEmpty(); // the original is unchanged
    }

    @Test
    void withDurationIfAbsentStillRejectsANonPositiveDuration() {
        Track track = Track.of(ID, "The Fool", ARTIST_ID);

        assertThatThrownBy(() -> track.withDurationIfAbsent(Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void withArtworkUrlIfAbsentSetsOnlyTheFirstUrl() {
        URI other = URI.create("https://lastfm-img.freetls.fastly.net/i/u/300x300/other.png");
        Track withoutArtwork = Track.of(ID, "The Fool", ARTIST_ID);

        Track first = withoutArtwork.withArtworkUrlIfAbsent(ARTWORK);
        Track later = first.withArtworkUrlIfAbsent(other);

        assertThat(first.artworkUrl()).contains(ARTWORK);
        assertThat(later).isSameAs(first);
    }

    @Test
    void withArtworkUrlIfAbsentStillRequiresHttps() {
        Track track = Track.of(ID, "The Fool", ARTIST_ID);

        assertThatThrownBy(() -> track.withArtworkUrlIfAbsent(URI.create("http://a/b.png")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void withAlbumIfAbsentRejectsNull() {
        Track track = Track.of(ID, "The Monster", ARTIST_ID);

        assertThatThrownBy(() -> track.withAlbumIfAbsent(null))
                .isInstanceOf(NullPointerException.class);
    }

    // --- validation ---

    @Test
    void rejectsNullId() {
        assertThatThrownBy(() -> Track.of(null, "Tempo", ARTIST_ID))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("track id");
    }

    @Test
    void rejectsNullArtistId() {
        assertThatThrownBy(() -> Track.of(ID, "Tempo", null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("artist id");
    }

    @Test
    void rejectsNullOptionals() {
        // Absent values must be Optional.empty(), never null.
        assertThatThrownBy(
                        () ->
                                new Track(
                                        ID,
                                        "Tempo",
                                        ARTIST_ID,
                                        null,
                                        Optional.empty(),
                                        Optional.empty()))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("Optional.empty()");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsMissingTitle(String title) {
        assertThatThrownBy(() -> Track.of(ID, title, ARTIST_ID))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("track title");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void rejectsNonPositiveDuration(long seconds) {
        Optional<Duration> duration = Optional.of(Duration.ofSeconds(seconds));

        assertThatThrownBy(
                        () ->
                                new Track(
                                        ID,
                                        "Tempo",
                                        ARTIST_ID,
                                        Optional.empty(),
                                        duration,
                                        Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("duration");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://lastfm-img.freetls.fastly.net/i/u/300x300/a.png",
                "file:///C:/Users/someone/cover.png",
                "/relative/cover.png"
            })
    void rejectsArtworkUrlsThatAreNotAbsoluteHttps(String url) {
        Optional<URI> artwork = Optional.of(URI.create(url));

        assertThatThrownBy(
                        () ->
                                new Track(
                                        ID,
                                        "Tempo",
                                        ARTIST_ID,
                                        Optional.empty(),
                                        Optional.empty(),
                                        artwork))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("https");
    }
}
