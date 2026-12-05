package com.sonorune.infrastructure.webscrobbler.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.sonorune.core.application.service.ListeningEventProcessor;
import com.sonorune.core.application.service.PlayRecorder;
import com.sonorune.core.application.service.PlaybackTracker;
import com.sonorune.core.domain.model.NowPlaying;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.infrastructure.database.configuration.DatabaseMigrator;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import com.sonorune.infrastructure.database.repository.JdbcAlbumRepository;
import com.sonorune.infrastructure.database.repository.JdbcArtistRepository;
import com.sonorune.infrastructure.database.repository.JdbcListeningEventRepository;
import com.sonorune.infrastructure.database.repository.JdbcTrackRepository;
import com.sonorune.infrastructure.filesystem.JsonLinesPendingPlayStore;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerParser;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookResult;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Integration test of the whole processing chain: the real parser, adapter, processor, and JDBC
 * repositories on a temporary database, fed with the real payloads captured in the spike.
 */
class WebScrobblerSinkTest {

    private static final Clock CLOCK =
            Clock.fixed(Instant.ofEpochSecond(1_796_320_000L), ZoneOffset.UTC);

    @TempDir Path tempDir;

    private JdbcListeningEventRepository events;
    private PlaybackTracker playback;
    private WebScrobblerSink sink;

    @BeforeEach
    void setUp() {
        sink = sinkFor(new SqliteConnectionFactory(tempDir.resolve("sonorune.db")), true);
    }

    // --- scrobbles are saved ---

    @Test
    void savesARealScrobble() throws IOException {
        assertThat(sink.accept(fixture("scrobble.json"))).isEqualTo(WebhookResult.ACCEPTED);

        List<RecentPlay> recent = events.findMostRecent(5);
        assertThat(recent).hasSize(1);
        assertThat(recent.get(0).trackTitle()).isEqualTo("The Monster");
        assertThat(recent.get(0).artistName()).isEqualTo("Eminem");
        assertThat(recent.get(0).albumTitle()).contains("The Marshall Mathers LP2 (Deluxe)");
        assertThat(recent.get(0).artworkUrl()).isPresent();
        assertThat(recent.get(0).playedAt()).isEqualTo(Instant.ofEpochSecond(1_796_318_179L));
    }

    @Test
    void savesAScrobbleDeliveredTwiceOnlyOnce() throws IOException {
        sink.accept(fixture("scrobble.json"));

        assertThat(sink.accept(fixture("scrobble.json"))).isEqualTo(WebhookResult.ACCEPTED);
        assertThat(events.findMostRecent(5)).hasSize(1);
    }

    @Test
    void ordersSavedPlaysByWhenTheyStarted() throws IOException {
        sink.accept(fixture("scrobble.json")); // "The Monster", started …179
        sink.accept(fixture("scrobble-unknown-duration.json")); // "The Fool", started …429

        assertThat(events.findMostRecent(5))
                .extracting(RecentPlay::trackTitle)
                .containsExactly("The Fool", "The Monster");
    }

    @Test
    void keepsTheGoodPlaysOfACachedScrobbleWhenOneIsUnusable() {
        String twoSongs =
                """
                {"eventName":"scrobble","time":1796318304889,"data":{"songs":[
                  {"processed":{"track":"Tempo","artist":"Lizzo"},"metadata":{"startTimestamp":1796318100}},
                  {"processed":{"track":"","artist":""},"metadata":{"startTimestamp":1796318200}}
                ]}}
                """;

        assertThat(sink.accept(twoSongs.getBytes(StandardCharsets.UTF_8)))
                .isEqualTo(WebhookResult.ACCEPTED);
        assertThat(events.findMostRecent(5))
                .extracting(RecentPlay::trackTitle)
                .containsExactly("Tempo");
    }

    @Test
    void acceptsAScrobbleWithoutUsableMetadataButSavesNothing() {
        byte[] noTitle =
                "{\"eventName\":\"scrobble\",\"data\":{\"song\":{\"processed\":{\"artist\":\"Lizzo\"}}}}"
                        .getBytes(StandardCharsets.UTF_8);

        assertThat(sink.accept(noTitle)).isEqualTo(WebhookResult.ACCEPTED);
        assertThat(events.findMostRecent(5)).isEmpty();
    }

    @Test
    void keepsAPlayTheHistoryCantTakeAndRepliesOk() throws IOException {
        // A factory pointing at a directory can never open the database.
        WebScrobblerSink broken =
                sinkFor(
                        new SqliteConnectionFactory(tempDir),
                        false,
                        tempDir.resolve("pending.jsonl"));

        assertThat(broken.accept(fixture("scrobble.json"))).isEqualTo(WebhookResult.ACCEPTED);
        assertThat(new JsonLinesPendingPlayStore(tempDir.resolve("pending.jsonl")).findAll())
                .extracting(PlayReport::trackTitle)
                .containsExactly("The Monster");
    }

    @Test
    void reportsAPlayThatCanNeitherBeSavedNorKeptSoWebScrobblerShowsAnError() throws IOException {
        // Neither the database nor the pending file (a folder) can be written.
        WebScrobblerSink broken = sinkFor(new SqliteConnectionFactory(tempDir), false, tempDir);

        assertThat(broken.accept(fixture("scrobble.json"))).isEqualTo(WebhookResult.FAILED);
    }

    // --- playback events update memory only ---

    @Test
    void tracksNowPlayingWithoutSavingAnything() throws IOException {
        assertThat(sink.accept(fixture("nowplaying.json"))).isEqualTo(WebhookResult.ACCEPTED);

        assertThat(currentTitle()).isEqualTo("The Monster");
        assertThat(events.findMostRecent(5)).isEmpty(); // never persisted
    }

    @Test
    void tracksPauseAndResume() throws IOException {
        sink.accept(fixture("paused.json"));
        assertThat(playback.current().map(NowPlaying::paused)).contains(true);

        sink.accept(fixture("resumedplaying.json"));
        assertThat(playback.current().map(NowPlaying::paused)).contains(false);
    }

    @Test
    void theCorrectedNowPlayingWinsOverTheTrackChangeGlitch() throws IOException {
        // Real spike data: the glitched event ("Love Me Insane") was sent first; "Bad at Love"
        // (paused/resumed fixtures) was sent later.
        sink.accept(fixture("resumedplaying.json"));
        sink.accept(fixture("nowplaying-track-change-glitch.json")); // older: ignored

        assertThat(currentTitle()).isEqualTo("Bad at Love");
    }

    // --- everything else ---

    @ParameterizedTest
    @ValueSource(strings = {"", "not json", "[]", "{}"})
    void rejectsMalformedBodies(String body) {
        assertThat(sink.accept(body.getBytes(StandardCharsets.UTF_8)))
                .isEqualTo(WebhookResult.MALFORMED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"loved", "somethingNew"})
    void acceptsAndIgnoresOtherEvents(String eventName) {
        byte[] body =
                ("{\"eventName\":\"" + eventName + "\",\"data\":{}}")
                        .getBytes(StandardCharsets.UTF_8);

        assertThat(sink.accept(body)).isEqualTo(WebhookResult.ACCEPTED);
        assertThat(events.findMostRecent(5)).isEmpty();
        assertThat(playback.current()).isEmpty();
    }

    @Test
    void acceptsAPlaybackEventWithoutASong() {
        byte[] body = "{\"eventName\":\"paused\"}".getBytes(StandardCharsets.UTF_8);

        assertThat(sink.accept(body)).isEqualTo(WebhookResult.ACCEPTED);
        assertThat(playback.current()).isEmpty();
    }

    // --- unusable events are answered, never saved (M8) ---

    @Test
    void acceptsAScrobbleWithoutAnySongAndSavesNothing() {
        byte[] noSong =
                "{\"eventName\":\"scrobble\",\"time\":1796318304889,\"data\":{}}"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(sink.accept(noSong)).isEqualTo(WebhookResult.ACCEPTED);
        assertThat(events.findMostRecent(5)).isEmpty();
    }

    @Test
    void ignoresANowPlayingWithoutATitle() {
        byte[] blank =
                ("{\"eventName\":\"nowplaying\",\"time\":1796318304889,\"data\":{\"song\":"
                                + "{\"parsed\":{\"track\":\" \",\"artist\":\"Eminem\"}}}}")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(sink.accept(blank)).isEqualTo(WebhookResult.ACCEPTED);
        assertThat(playback.current()).isEmpty();
    }

    @Test
    void tracksANowPlayingWithoutTheEventTimeUsingTheSongsStartTime() {
        // No outer "time": the song's own start time is enough, and arrival time orders it.
        byte[] noEventTime =
                ("{\"eventName\":\"nowplaying\",\"data\":{\"song\":{\"parsed\":"
                                + "{\"track\":\"Tempo\",\"artist\":\"Lizzo\"},"
                                + "\"metadata\":{\"startTimestamp\":1796318100}}}}")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(sink.accept(noEventTime)).isEqualTo(WebhookResult.ACCEPTED);
        assertThat(currentTitle()).isEqualTo("Tempo");
    }

    @Test
    void ignoresANowPlayingWithNoTimeAtAll() {
        // Real payloads always carry a time; without any, no valid play can be built.
        byte[] noTime =
                ("{\"eventName\":\"nowplaying\",\"data\":{\"song\":"
                                + "{\"parsed\":{\"track\":\"Tempo\",\"artist\":\"Lizzo\"}}}}")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(sink.accept(noTime)).isEqualTo(WebhookResult.ACCEPTED);
        assertThat(playback.current()).isEmpty();
    }

    // --- helpers ---

    private WebScrobblerSink sinkFor(SqliteConnectionFactory database, boolean migrate) {
        return sinkFor(database, migrate, tempDir.resolve("pending-plays.jsonl"));
    }

    private WebScrobblerSink sinkFor(
            SqliteConnectionFactory database, boolean migrate, Path pendingFile) {
        if (migrate) {
            new DatabaseMigrator(database).migrate();
        }
        events = new JdbcListeningEventRepository(database, CLOCK);
        playback = new PlaybackTracker(Clock.systemUTC());
        ListeningEventProcessor processor =
                new ListeningEventProcessor(
                        new JdbcArtistRepository(database),
                        new JdbcAlbumRepository(database),
                        new JdbcTrackRepository(database),
                        events);
        PlayRecorder recorder =
                new PlayRecorder(processor, new JsonLinesPendingPlayStore(pendingFile));
        return new WebScrobblerSink(
                new WebScrobblerParser(), new WebScrobblerAdapter(), recorder, playback);
    }

    private String currentTitle() {
        return playback.current().orElseThrow().song().trackTitle();
    }

    private static byte[] fixture(String name) throws IOException {
        try (InputStream in =
                WebScrobblerSinkTest.class.getResourceAsStream("/webscrobbler/" + name)) {
            assertThat(in).as("fixture %s", name).isNotNull();
            return in.readAllBytes();
        }
    }
}
