package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PlayReportTest {

    // Values from the real "The Monster" scrobble captured in the Web Scrobbler spike.
    private static final Instant PLAYED_AT = Instant.ofEpochSecond(1_796_318_179L);
    private static final URI ARTWORK =
            URI.create("https://yt3.googleusercontent.com/example=w544-h544-l90-rj");

    /** A complete, valid report; tests change one value at a time. */
    private static PlayReport report(
            String title,
            String artist,
            Optional<String> album,
            Optional<Duration> duration,
            Optional<URI> artwork) {
        return new PlayReport(
                title,
                artist,
                album,
                Optional.empty(),
                duration,
                artwork,
                PLAYED_AT,
                Optional.of("youtube-music"));
    }

    private static PlayReport minimal(String title, String artist) {
        return report(title, artist, Optional.empty(), Optional.empty(), Optional.empty());
    }

    @Test
    void keepsAllValues() {
        PlayReport report =
                report(
                        "The Monster",
                        "Eminem",
                        Optional.of("The Marshall Mathers LP2 (Deluxe)"),
                        Optional.of(Duration.ofSeconds(250)),
                        Optional.of(ARTWORK));

        assertThat(report.trackTitle()).isEqualTo("The Monster");
        assertThat(report.artistName()).isEqualTo("Eminem");
        assertThat(report.albumTitle()).contains("The Marshall Mathers LP2 (Deluxe)");
        assertThat(report.albumArtistName()).isEmpty();
        assertThat(report.duration()).contains(Duration.ofSeconds(250));
        assertThat(report.artworkUrl()).contains(ARTWORK);
        assertThat(report.playedAt()).isEqualTo(PLAYED_AT);
        assertThat(report.source()).contains("youtube-music");
    }

    @Test
    void stripsRequiredText() {
        PlayReport report = minimal("  WHO I WAS ", " NF & mgk ");

        assertThat(report.trackTitle()).isEqualTo("WHO I WAS");
        assertThat(report.artistName()).isEqualTo("NF & mgk");
    }

    @Test
    void dropsFractionsOfASecondFromPlayedAt() {
        PlayReport report =
                new PlayReport(
                        "Tempo",
                        "Lizzo",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        PLAYED_AT.plusMillis(500),
                        Optional.empty());

        assertThat(report.playedAt()).isEqualTo(PLAYED_AT);
    }

    // --- required values reject the play ---

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsMissingTrackTitle(String title) {
        assertThatThrownBy(() -> minimal(title, "Lizzo"))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("track title");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsMissingArtistName(String artist) {
        assertThatThrownBy(() -> minimal("Tempo", artist))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("artist name");
    }

    @Test
    void rejectsMissingPlayedAt() {
        assertThatThrownBy(
                        () ->
                                new PlayReport(
                                        "Tempo",
                                        "Lizzo",
                                        Optional.empty(),
                                        Optional.empty(),
                                        Optional.empty(),
                                        Optional.empty(),
                                        null,
                                        Optional.empty()))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("start time");
    }

    // --- bad optional values become absent instead of rejecting the play ---

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void treatsBlankAlbumAsAbsent(String blank) {
        PlayReport report =
                report("Tempo", "Lizzo", Optional.of(blank), Optional.empty(), Optional.empty());

        assertThat(report.albumTitle()).isEmpty();
    }

    @Test
    void stripsOptionalText() {
        PlayReport report =
                report(
                        "Tempo",
                        "Lizzo",
                        Optional.of(" Cuz I Love You (Super Deluxe) "),
                        Optional.empty(),
                        Optional.empty());

        assertThat(report.albumTitle()).contains("Cuz I Love You (Super Deluxe)");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void treatsNonPositiveDurationAsAbsent(long seconds) {
        PlayReport report =
                report(
                        "Tempo",
                        "Lizzo",
                        Optional.empty(),
                        Optional.of(Duration.ofSeconds(seconds)),
                        Optional.empty());

        assertThat(report.duration()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://lastfm-img.freetls.fastly.net/i/u/300x300/a.png",
                "file:///C:/Users/someone/cover.png",
                "/relative/cover.png"
            })
    void treatsDisallowedArtworkUrlAsAbsent(String url) {
        PlayReport report =
                report(
                        "Tempo",
                        "Lizzo",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(URI.create(url)));

        assertThat(report.artworkUrl()).isEmpty();
    }

    @Test
    void rejectsNullOptionals() {
        assertThatThrownBy(() -> report("Tempo", "Lizzo", null, Optional.empty(), Optional.empty()))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("Optional.empty()");
    }

    // --- album owner ---

    @Test
    void albumOwnerIsTheTrackArtistWhenNoAlbumArtistIsKnown() {
        assertThat(minimal("The Monster", "Eminem").albumOwnerName()).isEqualTo("Eminem");
    }

    @Test
    void albumOwnerIsTheAlbumArtistWhenKnown() {
        PlayReport report =
                new PlayReport(
                        "Rap God",
                        "Eminem feat. Someone",
                        Optional.of("The Marshall Mathers LP2"),
                        Optional.of("Eminem"),
                        Optional.empty(),
                        Optional.empty(),
                        PLAYED_AT,
                        Optional.empty());

        assertThat(report.albumOwnerName()).isEqualTo("Eminem");
    }
}
