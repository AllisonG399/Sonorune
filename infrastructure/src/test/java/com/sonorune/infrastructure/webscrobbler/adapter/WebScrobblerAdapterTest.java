package com.sonorune.infrastructure.webscrobbler.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.infrastructure.webscrobbler.parser.ParsedSong;
import com.sonorune.infrastructure.webscrobbler.parser.ProcessedSong;
import com.sonorune.infrastructure.webscrobbler.parser.SongConnector;
import com.sonorune.infrastructure.webscrobbler.parser.SongMetadata;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerData;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerEvent;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerParser;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerSong;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WebScrobblerAdapterTest {

    private static final String YOUTUBE_ART =
            "https://yt3.googleusercontent.com/example=w544-h544-l90-rj";
    private static final long START_SECONDS = 1_796_318_179L;
    private static final long EVENT_MILLIS = 1_796_318_304_889L;

    private final WebScrobblerAdapter adapter = new WebScrobblerAdapter();
    private final WebScrobblerParser parser = new WebScrobblerParser();

    // --- real payloads, through the real parser ---

    @Test
    void mapsARealScrobble() throws IOException {
        List<PlayReport> reports = adapter.toPlayReports(parser.parse(fixture("scrobble.json")));

        assertThat(reports).hasSize(1);
        PlayReport play = reports.get(0);
        assertThat(play.trackTitle()).isEqualTo("The Monster");
        assertThat(play.artistName()).isEqualTo("Eminem");
        assertThat(play.albumTitle()).contains("The Marshall Mathers LP2 (Deluxe)");
        assertThat(play.albumArtistName()).isEmpty();
        assertThat(play.duration()).contains(Duration.ofSeconds(250));
        assertThat(play.playedAt()).isEqualTo(Instant.ofEpochSecond(START_SECONDS));
        assertThat(play.artworkUrl().orElseThrow().getHost())
                .isEqualTo("yt3.googleusercontent.com"); // the page's own artwork
        assertThat(play.source()).contains("youtube-music");
    }

    @Test
    void mapsARealScrobbleWithUnknownDuration() throws IOException {
        PlayReport play =
                adapter.toPlayReports(parser.parse(fixture("scrobble-unknown-duration.json")))
                        .get(0);

        assertThat(play.trackTitle()).isEqualTo("The Fool");
        assertThat(play.artistName()).isEqualTo("Qveen Herby & THOT SQUAD"); // one credit
        assertThat(play.duration()).isEmpty();
        assertThat(play.artworkUrl()).isPresent(); // YouTube artwork is still there
    }

    @Test
    void mapsAPlayWithNoAlbum() throws IOException {
        WebScrobblerEvent event = parser.parse(fixture("nowplaying-missing-album.json"));

        PlayReport play = adapter.toPlayReport(event.data().song(), event.time());

        assertThat(play.trackTitle()).isEqualTo("Tempo");
        assertThat(play.albumTitle()).isEmpty();
    }

    // --- text: processed first, then parsed ---

    @Test
    void prefersProcessedText() {
        PlayReport play =
                map(
                        song(
                                new ParsedSong(
                                        "Bad At Love", "halsey", null, null, null, null, null),
                                new ProcessedSong("Bad at Love", "Halsey", null, null, null),
                                START_SECONDS,
                                null));

        assertThat(play.trackTitle()).isEqualTo("Bad at Love");
        assertThat(play.artistName()).isEqualTo("Halsey");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void fallsBackToParsedTextWhenProcessedIsBlank(String blank) {
        PlayReport play =
                map(
                        song(
                                new ParsedSong(
                                        "Tempo", "Lizzo", "Cuz I Love You", null, null, null, null),
                                new ProcessedSong(blank, blank, blank, null, null),
                                START_SECONDS,
                                null));

        assertThat(play.trackTitle()).isEqualTo("Tempo");
        assertThat(play.artistName()).isEqualTo("Lizzo");
        assertThat(play.albumTitle()).contains("Cuz I Love You");
    }

    @Test
    void fallsBackToParsedTextWhenProcessedIsMissing() {
        PlayReport play =
                map(
                        song(
                                new ParsedSong("Tempo", "Lizzo", null, null, 175.0, null, null),
                                null,
                                START_SECONDS,
                                null));

        assertThat(play.trackTitle()).isEqualTo("Tempo");
        assertThat(play.duration()).contains(Duration.ofSeconds(175));
    }

    @Test
    void rejectsAPlayWithNoTitleAnywhere() {
        WebScrobblerSong noTitle =
                song(
                        new ParsedSong(null, "Lizzo", null, null, null, null, null),
                        new ProcessedSong(" ", "Lizzo", null, null, null),
                        START_SECONDS,
                        null);

        assertThatThrownBy(() -> map(noTitle))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("track title");
    }

    @Test
    void rejectsAPlayWithNoArtistAnywhere() {
        WebScrobblerSong noArtist =
                song(null, new ProcessedSong("Tempo", null, null, null, null), START_SECONDS, null);

        assertThatThrownBy(() -> map(noArtist))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("artist name");
    }

    // --- start time ---

    @Test
    void fallsBackToTheEventTimeWithoutAStartTimestamp() {
        WebScrobblerSong song = song(null, tempo(), null, null);

        assertThat(adapter.toPlayReport(song, EVENT_MILLIS).playedAt())
                .isEqualTo(
                        Instant.ofEpochMilli(EVENT_MILLIS)
                                .truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    @Test
    void ignoresANonPositiveStartTimestamp() {
        WebScrobblerSong song = song(null, tempo(), 0L, null);

        assertThat(adapter.toPlayReport(song, EVENT_MILLIS).playedAt())
                .isEqualTo(Instant.ofEpochSecond(EVENT_MILLIS / 1000));
    }

    @Test
    void rejectsAPlayWithNoTimeAtAll() {
        WebScrobblerSong song = song(null, tempo(), null, null);

        assertThatThrownBy(() -> adapter.toPlayReport(song, null))
                .isInstanceOf(InvalidMetadataException.class)
                .hasMessageContaining("start time");
    }

    // --- duration ---

    @Test
    void keepsFractionalSeconds() {
        WebScrobblerSong song =
                song(
                        null,
                        new ProcessedSong("Tempo", "Lizzo", null, null, 181.6),
                        START_SECONDS,
                        null);

        assertThat(map(song).duration()).contains(Duration.ofMillis(181_600));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -5, Double.NaN, Double.POSITIVE_INFINITY})
    void treatsUnusableDurationsAsAbsent(double seconds) {
        WebScrobblerSong song =
                song(
                        null,
                        new ProcessedSong("Tempo", "Lizzo", null, null, seconds),
                        START_SECONDS,
                        null);

        assertThat(map(song).duration()).isEmpty();
    }

    // --- artwork: the page's own artwork only; Last.fm is never used ---

    @Test
    void usesThePageArtwork() {
        assertThat(map(withPageArtwork(YOUTUBE_ART)).artworkUrl())
                .contains(URI.create(YOUTUBE_ART));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"http://yt3.googleusercontent.com/a", "not a url at all", " ", "/cover.png"})
    void hasNoArtworkWhenThePageArtworkIsUnusable(String pageArt) {
        assertThat(map(withPageArtwork(pageArt)).artworkUrl()).isEmpty();
    }

    @Test
    void neverUsesLastFmArtworkEvenWhenItIsTheOnlyArtwork() {
        // Sonorune replaces Last.fm: Web Scrobbler's Last.fm cover URL is ignored.
        String payload =
                """
                {"eventName":"scrobble","data":{"song":{
                  "processed":{"track":"Tempo","artist":"Lizzo"},
                  "parsed":{"trackArt":null},
                  "metadata":{"startTimestamp":1796318100,
                    "trackArtUrl":"https://lastfm-img.freetls.fastly.net/i/u/300x300/a.png"}}}}
                """;

        PlayReport play =
                adapter.toPlayReports(parser.parse(payload.getBytes(StandardCharsets.UTF_8)))
                        .get(0);

        assertThat(play.artworkUrl()).isEmpty();
    }

    // --- scrobble events ---

    @Test
    void mapsEverySongOfACachedScrobble() {
        WebScrobblerSong first = song(null, tempo(), START_SECONDS, null);
        WebScrobblerSong second =
                song(
                        null,
                        new ProcessedSong("The Fool", "Qveen Herby", null, null, null),
                        START_SECONDS + 200,
                        null);
        WebScrobblerEvent event =
                new WebScrobblerEvent(
                        "scrobble",
                        EVENT_MILLIS,
                        new WebScrobblerData(first, List.of(first, second), false));

        assertThat(adapter.toPlayReports(event))
                .extracting(PlayReport::trackTitle)
                .containsExactly("Tempo", "The Fool");
    }

    @Test
    void usesTheSingleSongWhenThereIsNoList() {
        WebScrobblerEvent event =
                new WebScrobblerEvent(
                        "scrobble",
                        EVENT_MILLIS,
                        new WebScrobblerData(song(null, tempo(), START_SECONDS, null), null, null));

        assertThat(adapter.toPlayReports(event)).hasSize(1);
    }

    @Test
    void rejectsAScrobbleWithoutASong() {
        WebScrobblerEvent noData = new WebScrobblerEvent("scrobble", EVENT_MILLIS, null);
        WebScrobblerEvent emptyData =
                new WebScrobblerEvent(
                        "scrobble", EVENT_MILLIS, new WebScrobblerData(null, List.of(), null));

        assertThatThrownBy(() -> adapter.toPlayReports(noData))
                .isInstanceOf(InvalidMetadataException.class);
        assertThatThrownBy(() -> adapter.toPlayReports(emptyData))
                .isInstanceOf(InvalidMetadataException.class);
    }

    // --- helpers ---

    private PlayReport map(WebScrobblerSong song) {
        return adapter.toPlayReport(song, EVENT_MILLIS);
    }

    private static ProcessedSong tempo() {
        return new ProcessedSong("Tempo", "Lizzo", null, null, null);
    }

    private static WebScrobblerSong withPageArtwork(String pageArt) {
        return new WebScrobblerSong(
                new ParsedSong(null, null, null, null, null, null, pageArt),
                tempo(),
                new SongMetadata(START_SECONDS),
                null);
    }

    private static WebScrobblerSong song(
            ParsedSong parsed, ProcessedSong processed, Long startSeconds, String connectorId) {
        return new WebScrobblerSong(
                parsed,
                processed,
                new SongMetadata(startSeconds),
                connectorId == null ? null : new SongConnector(connectorId, null));
    }

    private static byte[] fixture(String name) throws IOException {
        try (InputStream in =
                WebScrobblerAdapterTest.class.getResourceAsStream("/webscrobbler/" + name)) {
            assertThat(in).as("fixture %s", name).isNotNull();
            return in.readAllBytes();
        }
    }
}
