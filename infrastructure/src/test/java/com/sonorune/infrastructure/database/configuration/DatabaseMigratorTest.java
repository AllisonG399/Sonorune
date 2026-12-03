package com.sonorune.infrastructure.database.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.ports.RepositoryException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Integration test for the V1 migration (ADR 0006): runs Flyway against a temporary SQLite file and
 * checks that the schema enforces the identity and integrity rules.
 */
class DatabaseMigratorTest {

    @TempDir Path tempDir;

    private SqliteConnectionFactory factory;

    @BeforeEach
    void setUp() {
        factory = new SqliteConnectionFactory(tempDir.resolve("sonorune.db"));
    }

    // --- running migrations ---

    @Test
    void appliesV1OnceAndThenNothing() {
        DatabaseMigrator migrator = new DatabaseMigrator(factory);

        assertThat(migrator.migrate()).isEqualTo(1); // fresh database: V1 runs
        assertThat(migrator.migrate()).isZero(); // already current: safe to run on every start
    }

    @Test
    void createsTheTablesAndTheRecentPlaysIndex() throws SQLException {
        migrate();

        assertThat(schemaObjects("table"))
                .contains("artist", "album", "track", "listening_event", "flyway_schema_history");
        assertThat(schemaObjects("index")).contains("listening_event_recent");
    }

    @Test
    void wrapsFailuresInRepositoryException() {
        // A directory can't be opened as a database file.
        DatabaseMigrator migrator = new DatabaseMigrator(new SqliteConnectionFactory(tempDir));

        assertThatThrownBy(migrator::migrate)
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("migrate");
    }

    // --- foreign keys ---

    @Test
    void rejectsAnAlbumForAMissingArtist() {
        migrate();

        assertThatThrownBy(
                        () ->
                                execute(
                                        "INSERT INTO album (artist_id, title, title_key)"
                                                + " VALUES (99, 'Fear', 'fear')"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("FOREIGN KEY");
    }

    @Test
    void rejectsAPlayOfAMissingTrack() {
        migrate();

        assertThatThrownBy(
                        () ->
                                execute(
                                        "INSERT INTO listening_event (track_id, played_at,"
                                                + " received_at) VALUES (99, 1, 1)"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("FOREIGN KEY");
    }

    // --- identity rules (unique constraints) ---

    @Test
    void allowsOnlyOneArtistPerNameKey() throws SQLException {
        migrate();
        execute("INSERT INTO artist (name, name_key) VALUES ('Halsey', 'halsey')");

        assertThatThrownBy(
                        () ->
                                execute(
                                        "INSERT INTO artist (name, name_key) VALUES ('HALSEY',"
                                                + " 'halsey')"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("UNIQUE");
    }

    @Test
    void allowsTheSameAlbumTitleForDifferentArtists() throws SQLException {
        migrate();
        insertTwoArtists();
        execute(
                "INSERT INTO album (artist_id, title, title_key) VALUES (1, 'Greatest Hits',"
                        + " 'greatest hits')");

        assertThatCode(
                        () ->
                                execute(
                                        "INSERT INTO album (artist_id, title, title_key)"
                                                + " VALUES (2, 'Greatest Hits', 'greatest hits')"))
                .doesNotThrowAnyException();
        assertThatThrownBy(
                        () ->
                                execute(
                                        "INSERT INTO album (artist_id, title, title_key)"
                                                + " VALUES (1, 'greatest hits', 'greatest hits')"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("UNIQUE");
    }

    @Test
    void allowsOnlyOneTrackPerArtistAndTitleKey() throws SQLException {
        migrate();
        insertTwoArtists();
        execute(
                "INSERT INTO track (artist_id, title, title_key) VALUES (1, 'Bad At Love', 'bad at"
                        + " love')");

        assertThatThrownBy(
                        () ->
                                execute(
                                        "INSERT INTO track (artist_id, title, title_key)"
                                                + " VALUES (1, 'Bad at Love', 'bad at love')"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("UNIQUE");
    }

    @Test
    void rejectsADuplicatePlayButAllowsARepeatPlay() throws SQLException {
        migrate();
        insertTwoArtists();
        execute(
                "INSERT INTO track (artist_id, title, title_key) VALUES (1, 'I''m not Pretty',"
                        + " 'i''m not pretty')");
        execute(
                "INSERT INTO listening_event (track_id, played_at, received_at) VALUES (1, 556,"
                        + " 600)");

        // Same track, same start time: a duplicate delivery.
        assertThatThrownBy(
                        () ->
                                execute(
                                        "INSERT INTO listening_event (track_id, played_at,"
                                                + " received_at) VALUES (1, 556, 601)"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("UNIQUE");
        // Same track, new start time: a genuine repeat play.
        assertThatCode(
                        () ->
                                execute(
                                        "INSERT INTO listening_event (track_id, played_at,"
                                                + " received_at) VALUES (1, 676, 720)"))
                .doesNotThrowAnyException();
    }

    // --- column rules ---

    @Test
    void rejectsANonPositiveDurationButAllowsAMissingOne() throws SQLException {
        migrate();
        insertTwoArtists();

        assertThatThrownBy(
                        () ->
                                execute(
                                        "INSERT INTO track (artist_id, title, title_key,"
                                            + " duration_seconds) VALUES (1, 'Tempo', 'tempo', 0)"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("CHECK");
        assertThatCode(
                        () ->
                                execute(
                                        "INSERT INTO track (artist_id, title, title_key,"
                                                + " duration_seconds) VALUES (1, 'Tempo', 'tempo',"
                                                + " NULL)"))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsValuesOfTheWrongType() throws SQLException {
        // STRICT tables: text in an INTEGER column is an error, not silently stored.
        migrate();
        insertTwoArtists();
        execute("INSERT INTO track (artist_id, title, title_key) VALUES (1, 'Tempo', 'tempo')");

        assertThatThrownBy(
                        () ->
                                execute(
                                        "INSERT INTO listening_event (track_id, played_at,"
                                                + " received_at) VALUES (1, 'yesterday', 1)"))
                .isInstanceOf(SQLException.class);
    }

    // --- helpers ---

    private void migrate() {
        new DatabaseMigrator(factory).migrate();
    }

    private void insertTwoArtists() throws SQLException {
        execute("INSERT INTO artist (id, name, name_key) VALUES (1, 'Eminem', 'eminem')");
        execute("INSERT INTO artist (id, name, name_key) VALUES (2, 'Halsey', 'halsey')");
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = factory.open();
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private List<String> schemaObjects(String type) throws SQLException {
        List<String> names = new ArrayList<>();
        try (Connection connection = factory.open();
                Statement statement = connection.createStatement();
                ResultSet result =
                        statement.executeQuery(
                                "SELECT name FROM sqlite_master WHERE type = '" + type + "'")) {
            while (result.next()) {
                names.add(result.getString("name"));
            }
        }
        return names;
    }
}
