package com.sonorune.infrastructure.database.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.ArtistId;
import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.domain.model.Track;
import com.sonorune.core.domain.model.TrackId;
import com.sonorune.core.ports.ListeningEventRepository;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import java.net.URI;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Integration test against a temporary, migrated SQLite database. */
class JdbcListeningEventRepositoryTest {

    // Real start times from the Web Scrobbler spike ("I'm not Pretty" played twice).
    private static final Instant FIRST_PLAY = Instant.ofEpochSecond(1_796_318_556L);
    private static final Instant REPEAT_PLAY = Instant.ofEpochSecond(1_796_318_676L);
    private static final Instant NOW = Instant.ofEpochSecond(1_796_320_000L);
    private static final URI ARTWORK =
            URI.create("https://yt3.googleusercontent.com/example=w544-h544-l90-rj");

    @TempDir Path tempDir;

    private SqliteConnectionFactory database;
    private ListeningEventRepository events;
    private TrackId notPretty;
    private TrackId monster;
    private TrackId tempo;

    @BeforeEach
    void setUp() {
        database = TestDatabase.migratedIn(tempDir);
        JdbcArtistRepository artists = new JdbcArtistRepository(database);
        JdbcAlbumRepository albums = new JdbcAlbumRepository(database);
        JdbcTrackRepository tracks = new JdbcTrackRepository(database);

        ArtistId jessia = artists.findOrCreate("Jessia").id();
        ArtistId eminem = artists.findOrCreate("Eminem").id();
        ArtistId lizzo = artists.findOrCreate("Lizzo").id();

        notPretty = tracks.findOrCreate("I'm not Pretty", jessia).id();

        // "The Monster": album, duration, and artwork all known.
        Track monsterTrack = tracks.findOrCreate("The Monster", eminem);
        tracks.update(
                new Track(
                        monsterTrack.id(),
                        monsterTrack.title(),
                        eminem,
                        Optional.of(
                                albums.findOrCreate("The Marshall Mathers LP2 (Deluxe)", eminem)
                                        .id()),
                        Optional.of(Duration.ofSeconds(250)),
                        Optional.of(ARTWORK)));
        monster = monsterTrack.id();

        // "Tempo": no album, no artwork.
        tempo = tracks.findOrCreate("Tempo", lizzo).id();

        events = new JdbcListeningEventRepository(database, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // --- saveIfAbsent: dedup ---

    @Test
    void savesANewPlay() {
        assertThat(events.saveIfAbsent(notPretty, FIRST_PLAY, Optional.of("youtube-music")))
                .isTrue();
    }

    @Test
    void ignoresADuplicateDeliveryOfTheSamePlay() {
        events.saveIfAbsent(notPretty, FIRST_PLAY, Optional.of("youtube-music"));

        assertThat(events.saveIfAbsent(notPretty, FIRST_PLAY, Optional.of("youtube-music")))
                .isFalse();
        assertThat(events.findMostRecent(10)).hasSize(1);
    }

    @Test
    void savesARepeatPlayOfTheSameTrack() {
        events.saveIfAbsent(notPretty, FIRST_PLAY, Optional.empty());

        assertThat(events.saveIfAbsent(notPretty, REPEAT_PLAY, Optional.empty())).isTrue();
        assertThat(events.findMostRecent(10)).hasSize(2);
    }

    @Test
    void comparesStartTimesInWholeSeconds() {
        events.saveIfAbsent(notPretty, FIRST_PLAY, Optional.empty());

        // Same play reported with milliseconds: still a duplicate.
        assertThat(events.saveIfAbsent(notPretty, FIRST_PLAY.plusMillis(865), Optional.empty()))
                .isFalse();
    }

    // --- saveIfAbsent: stored values ---

    @Test
    void recordsWhenThePlayWasSavedFromTheClock() throws SQLException {
        events.saveIfAbsent(notPretty, FIRST_PLAY, Optional.empty());

        assertThat(storedLong("received_at")).isEqualTo(NOW.getEpochSecond());
        assertThat(storedLong("played_at")).isEqualTo(FIRST_PLAY.getEpochSecond());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void storesABlankSourceAsAbsent(String blank) throws SQLException {
        events.saveIfAbsent(notPretty, FIRST_PLAY, Optional.of(blank));

        assertThat(storedText("source")).isNull();
    }

    @Test
    void storesTheSourceStripped() throws SQLException {
        events.saveIfAbsent(notPretty, FIRST_PLAY, Optional.of(" youtube-music "));

        assertThat(storedText("source")).isEqualTo("youtube-music");
    }

    @Test
    void failsForATrackThatDoesNotExist() {
        assertThatThrownBy(() -> events.saveIfAbsent(TrackId.of(999), FIRST_PLAY, Optional.empty()))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("999");
    }

    // --- findMostRecent ---

    @Test
    void returnsNothingWhenThereIsNoHistory() {
        assertThat(events.findMostRecent(5)).isEmpty();
    }

    @Test
    void returnsTheJoinedRowForTheUi() {
        events.saveIfAbsent(monster, FIRST_PLAY, Optional.of("youtube-music"));

        assertThat(events.findMostRecent(5))
                .containsExactly(
                        new RecentPlay(
                                FIRST_PLAY,
                                "The Monster",
                                "Eminem",
                                Optional.of("The Marshall Mathers LP2 (Deluxe)"),
                                Optional.of(ARTWORK)));
    }

    @Test
    void includesPlaysOfTracksWithoutAnAlbum() {
        // An inner JOIN on album would silently drop this play.
        events.saveIfAbsent(tempo, FIRST_PLAY, Optional.empty());

        RecentPlay play = events.findMostRecent(5).get(0);
        assertThat(play.trackTitle()).isEqualTo("Tempo");
        assertThat(play.albumTitle()).isEmpty();
        assertThat(play.artworkUrl()).isEmpty();
    }

    @Test
    void ordersByStartTimeNotByArrival() {
        // The older play arrives last (events can arrive out of order).
        events.saveIfAbsent(monster, REPEAT_PLAY, Optional.empty());
        events.saveIfAbsent(notPretty, FIRST_PLAY, Optional.empty());

        assertThat(titles(events.findMostRecent(5)))
                .containsExactly("The Monster", "I'm not Pretty");
    }

    @Test
    void ordersPlaysWithTheSameStartTimeNewestSavedFirst() {
        events.saveIfAbsent(monster, FIRST_PLAY, Optional.empty());
        events.saveIfAbsent(tempo, FIRST_PLAY, Optional.empty());

        assertThat(titles(events.findMostRecent(5))).containsExactly("Tempo", "The Monster");
    }

    @Test
    void returnsAtMostTheLimitNewestFirst() {
        for (int i = 0; i < 7; i++) {
            events.saveIfAbsent(notPretty, FIRST_PLAY.plusSeconds(i * 300L), Optional.empty());
        }

        List<RecentPlay> recent = events.findMostRecent(5);

        assertThat(recent).hasSize(5);
        assertThat(recent.get(0).playedAt()).isEqualTo(FIRST_PLAY.plusSeconds(6 * 300L));
        assertThat(recent.get(4).playedAt()).isEqualTo(FIRST_PLAY.plusSeconds(2 * 300L));
    }

    @Test
    void returnsAListThatCannotBeChanged() {
        events.saveIfAbsent(tempo, FIRST_PLAY, Optional.empty());

        assertThatThrownBy(() -> events.findMostRecent(5).clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void rejectsANonPositiveLimit(int limit) {
        assertThatThrownBy(() -> events.findMostRecent(limit))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theRecentPlaysQueryUsesTheIndexInsteadOfSorting() throws SQLException {
        // EXPLAIN QUERY PLAN shows how SQLite will run the query. "USE TEMP B-TREE FOR ORDER BY"
        // would mean it sorts every play; with the index it reads them already in order.
        StringBuilder plan = new StringBuilder();
        try (Connection connection = database.open();
                PreparedStatement explain =
                        connection.prepareStatement(
                                "EXPLAIN QUERY PLAN "
                                        + JdbcListeningEventRepository.RECENT_PLAYS)) {
            explain.setInt(1, 5);
            try (ResultSet row = explain.executeQuery()) {
                while (row.next()) {
                    plan.append(row.getString("detail")).append('\n');
                }
            }
        }

        assertThat(plan.toString())
                .contains("listening_event_recent")
                .doesNotContain("TEMP B-TREE");
    }

    @Test
    void wrapsStorageFailures() {
        ListeningEventRepository broken =
                new JdbcListeningEventRepository(TestDatabase.broken(tempDir), Clock.systemUTC());

        assertThatThrownBy(() -> broken.findMostRecent(5))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("recent plays");
    }

    // --- helpers ---

    private static List<String> titles(List<RecentPlay> plays) {
        return plays.stream().map(RecentPlay::trackTitle).toList();
    }

    private long storedLong(String column) throws SQLException {
        try (Connection connection = database.open();
                PreparedStatement select =
                        connection.prepareStatement("SELECT " + column + " FROM listening_event");
                ResultSet row = select.executeQuery()) {
            assertThat(row.next()).isTrue();
            return row.getLong(1);
        }
    }

    private String storedText(String column) throws SQLException {
        try (Connection connection = database.open();
                PreparedStatement select =
                        connection.prepareStatement("SELECT " + column + " FROM listening_event");
                ResultSet row = select.executeQuery()) {
            assertThat(row.next()).isTrue();
            return row.getString(1);
        }
    }
}
