package com.sonorune.infrastructure.webscrobbler.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Tested with the real, sanitised payloads captured in the Web Scrobbler spike (ADR 0005). */
class WebScrobblerParserTest {

    private final WebScrobblerParser parser = new WebScrobblerParser();

    // --- every captured payload parses ---

    @ParameterizedTest
    @ValueSource(
            strings = {
                "scrobble.json",
                "scrobble-unknown-duration.json",
                "nowplaying.json",
                "nowplaying-track-change-glitch.json",
                "nowplaying-missing-album.json",
                "nowplaying-non-ascii.json",
                "paused.json",
                "resumedplaying.json"
            })
    void parsesEveryCapturedPayload(String fixture) throws IOException {
        WebScrobblerEvent event = parser.parse(fixture(fixture));

        assertThat(event.eventName()).isNotBlank();
        assertThat(event.time()).isPositive();
        assertThat(event.data().song().processed().track()).isNotBlank();
    }

    // --- field by field, on real data ---

    @Test
    void readsAScrobble() throws IOException {
        WebScrobblerEvent event = parser.parse(fixture("scrobble.json"));

        assertThat(event.eventName()).isEqualTo("scrobble");
        assertThat(event.time()).isEqualTo(1_796_318_304_889L); // milliseconds
        assertThat(event.data().currentlyPlaying()).isTrue();
        assertThat(event.data().songs()).hasSize(1).containsExactly(event.data().song());

        WebScrobblerSong song = event.data().song();
        assertThat(song.processed().track()).isEqualTo("The Monster");
        assertThat(song.processed().artist()).isEqualTo("Eminem");
        assertThat(song.processed().album()).isEqualTo("The Marshall Mathers LP2 (Deluxe)");
        assertThat(song.processed().albumArtist()).isNull();
        assertThat(song.processed().duration()).isEqualTo(250.0);
        assertThat(song.parsed().duration()).isNull(); // YouTube Music never reports it
        assertThat(song.parsed().uniqueID()).isEqualTo("SQVkYgkMzhY");
        assertThat(song.parsed().trackArt()).startsWith("https://yt3.googleusercontent.com/");
        assertThat(song.metadata().startTimestamp()).isEqualTo(1_796_318_179L); // seconds
        assertThat(song.metadata().trackArtUrl()).startsWith("https://lastfm-img");
        assertThat(song.connector().id()).isEqualTo("youtube-music");
        assertThat(song.connector().label()).isEqualTo("YouTube Music");
    }

    @Test
    void leavesMissingValuesNull() throws IOException {
        WebScrobblerSong song =
                parser.parse(fixture("scrobble-unknown-duration.json")).data().song();

        assertThat(song.processed().duration()).isNull();
        assertThat(song.metadata().trackArtUrl()).isNull();
    }

    @Test
    void leavesAMissingAlbumNull() throws IOException {
        WebScrobblerSong song =
                parser.parse(fixture("nowplaying-missing-album.json")).data().song();

        assertThat(song.processed().album()).isNull();
        assertThat(song.parsed().album()).isNull();
    }

    @Test
    void decodesUtf8() throws IOException {
        WebScrobblerSong song = parser.parse(fixture("nowplaying-non-ascii.json")).data().song();

        assertThat(song.processed().artist()).isEqualTo("ADÉLA");
    }

    @Test
    void nowplayingHasNoSongsList() throws IOException {
        WebScrobblerEvent event = parser.parse(fixture("nowplaying.json"));

        assertThat(event.eventName()).isEqualTo("nowplaying");
        assertThat(event.data().songs()).isNull();
        assertThat(event.data().currentlyPlaying()).isNull();
    }

    // --- tolerant of what doesn't matter ---

    @Test
    void ignoresUnknownFields() {
        WebScrobblerEvent event =
                parse("{\"eventName\":\"loved\",\"brandNewField\":{\"x\":[1,2]},\"data\":{}}");

        assertThat(event.eventName()).isEqualTo("loved");
    }

    @Test
    void acceptsAMinimalPayload() {
        WebScrobblerEvent event = parse("{\"eventName\":\"paused\"}");

        assertThat(event.time()).isNull();
        assertThat(event.data()).isNull();
    }

    @Test
    void dropsNullEntriesFromSongsAndMakesItUnmodifiable() {
        WebScrobblerData data =
                parse("{\"eventName\":\"scrobble\",\"data\":{\"songs\":[null,{}]}}").data();

        assertThat(data.songs()).hasSize(1);
        assertThatThrownBy(() -> data.songs().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    // --- strict about what makes the payload unusable ---

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "not json",
                "null",
                "[]",
                "\"a string\"",
                "{\"eventName\":\"scrobble\"", // truncated
                "{\"eventName\":\"scrobble\"} trailing", // garbage after the object
                "{}", // no eventName
                "{\"eventName\":\"  \"}", // blank eventName
                "{\"eventName\":\"scrobble\",\"time\":\"yesterday\"}", // wrong type
                "{\"eventName\":\"scrobble\",\"data\":[]}" // wrong type
            })
    void rejectsUnusablePayloads(String body) {
        assertThatThrownBy(() -> parse(body)).isInstanceOf(MalformedPayloadException.class);
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> parser.parse(null)).isInstanceOf(NullPointerException.class);
    }

    // --- helpers ---

    private WebScrobblerEvent parse(String json) {
        return parser.parse(json.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] fixture(String name) throws IOException {
        try (InputStream in =
                WebScrobblerParserTest.class.getResourceAsStream("/webscrobbler/" + name)) {
            assertThat(in).as("fixture %s", name).isNotNull();
            return in.readAllBytes();
        }
    }
}
