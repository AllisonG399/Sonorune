package com.sonorune.infrastructure.database.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.infrastructure.database.configuration.DatabaseStatus.State;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs against temporary SQLite files, never the user's history. */
class DatabaseSetupTest {

    private static final String SHIPPED = "classpath:db/migration";
    private static final String UPGRADE = "classpath:db/test-upgrade";
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-04T15:00:00Z"), ZoneOffset.UTC);

    @TempDir Path tempDir;

    private Path databaseFile() {
        return tempDir.resolve("sonorune.db");
    }

    private Path backups() {
        return tempDir.resolve("backups");
    }

    private DatabaseSetup setup(SqliteConnectionFactory database, String... locations) {
        return new DatabaseSetup(
                database,
                new DatabaseMigrator(database, locations),
                new DatabaseBackup(database, backups(), CLOCK));
    }

    @Test
    void preparesANewHistory() {
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());

        assertThat(setup(database, SHIPPED).prepare()).isEqualTo(DatabaseStatus.READY);
        assertThat(tableCount(database)).isGreaterThanOrEqualTo(4);
        assertThat(backups()).doesNotExist(); // nothing to protect yet
    }

    @Test
    void anUpToDateHistoryIsReadyWithoutABackup() {
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());
        setup(database, SHIPPED).prepare();

        assertThat(setup(database, SHIPPED).prepare()).isEqualTo(DatabaseStatus.READY);
        assertThat(backups()).doesNotExist();
    }

    @Test
    void backsUpTheHistoryBeforeAnUpgrade() throws Exception {
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());
        setup(database, SHIPPED).prepare();
        insertArtist(database, "Halsey");

        assertThat(setup(database, SHIPPED, UPGRADE).prepare()).isEqualTo(DatabaseStatus.READY);

        List<Path> made = list(backups());
        assertThat(made).hasSize(1);
        assertThat(made.get(0).getFileName().toString())
                .isEqualTo("sonorune-20261204-150000-before-upgrade.db");
        // The backup is a working copy of the history from before the upgrade.
        SqliteConnectionFactory copy = new SqliteConnectionFactory(made.get(0));
        assertThat(artistNames(copy)).containsExactly("Halsey");
        assertThat(hasColumn(copy, "artist", "test_note")).isFalse();
        assertThat(hasColumn(database, "artist", "test_note")).isTrue();
    }

    @Test
    void reportsAFileThatIsNotADatabaseAsDamaged() throws IOException {
        Files.writeString(
                databaseFile(), "this is not a database, just text", StandardCharsets.UTF_8);
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());

        DatabaseStatus status = setup(database, SHIPPED).prepare();

        assertThat(status.state()).isEqualTo(State.DAMAGED);
        assertThat(Files.readString(databaseFile())).startsWith("this is not"); // left untouched
    }

    @Test
    void reportsADamagedPageAsDamaged() throws Exception {
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());
        setup(database, SHIPPED).prepare();
        for (int i = 0; i < 200; i++) {
            insertArtist(database, "Artist number " + i);
        }
        // Overwrite part of the file after the header: tables and index pages get garbage.
        byte[] bytes = Files.readAllBytes(databaseFile());
        for (int i = 4096; i < bytes.length; i += 7) {
            bytes[i] = (byte) 0xA5;
        }
        Files.write(databaseFile(), bytes);

        assertThat(setup(database, SHIPPED).prepare().state()).isEqualTo(State.DAMAGED);
    }

    @Test
    void reportsAHistoryThatCantBeOpenedAsUnavailable() throws IOException {
        Files.createDirectories(databaseFile()); // a folder where the file should be
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());

        assertThat(setup(database, SHIPPED).prepare().state()).isEqualTo(State.UNAVAILABLE);
    }

    @Test
    void theGateKeepsRepositoriesOutButNotTheSetup() throws Exception {
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());
        database.close("damaged (test)");

        assertThatThrownBy(database::open)
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("damaged (test)");
        assertThat(setup(database, SHIPPED).prepare()).isEqualTo(DatabaseStatus.READY);

        database.reopen();
        try (Connection connection = database.open()) {
            assertThat(connection.isValid(1)).isTrue();
        }
    }

    @Test
    void keepsOnlyTheNewestBackups() throws Exception {
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());
        setup(database, SHIPPED).prepare();
        for (int minute = 0; minute < DatabaseBackup.KEEP + 2; minute++) {
            Clock at =
                    Clock.fixed(
                            Instant.parse("2026-12-04T15:00:00Z").plusSeconds(60L * minute),
                            ZoneOffset.UTC);
            new DatabaseBackup(database, backups(), at).backUp("test");
        }

        assertThat(list(backups()))
                .extracting(path -> path.getFileName().toString())
                .containsExactly(
                        "sonorune-20261204-150200-test.db",
                        "sonorune-20261204-150300-test.db",
                        "sonorune-20261204-150400-test.db");
    }

    @Test
    void reportsAnUpgradeThatFailsAsUnavailable() throws Exception {
        // A real SQLite database, but not Sonorune's: Flyway refuses to touch its tables.
        try (Connection connection =
                        java.sql.DriverManager.getConnection("jdbc:sqlite:" + databaseFile());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE someone_elses_data (x TEXT)");
        }
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());

        assertThat(setup(database, SHIPPED).prepare().state()).isEqualTo(State.UNAVAILABLE);
    }

    @Test
    void neverUpgradesWithoutABackup() throws Exception {
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());
        setup(database, SHIPPED).prepare();
        Files.writeString(backups(), "a file where the backups folder should be");

        DatabaseStatus status = setup(database, SHIPPED, UPGRADE).prepare();

        assertThat(status.state()).isEqualTo(State.UNAVAILABLE);
        assertThat(hasColumn(database, "artist", "test_note")).isFalse(); // not upgraded
    }

    @Test
    void neverDeletesOtherFilesInTheBackupsFolder() throws Exception {
        SqliteConnectionFactory database = new SqliteConnectionFactory(databaseFile());
        setup(database, SHIPPED).prepare();
        Files.createDirectories(backups());
        Path mine = Files.writeString(backups().resolve("my-own-copy.db"), "mine");
        Path notes = Files.writeString(backups().resolve("sonorune-notes.txt"), "notes");
        for (int minute = 0; minute < DatabaseBackup.KEEP + 1; minute++) {
            Clock at =
                    Clock.fixed(
                            Instant.parse("2026-12-04T15:00:00Z").plusSeconds(60L * minute),
                            ZoneOffset.UTC);
            new DatabaseBackup(database, backups(), at).backUp("test");
        }

        assertThat(mine).exists();
        assertThat(notes).exists();
    }

    @Test
    void reportsAFolderThatCantBeCreated() throws Exception {
        Path blocker = Files.writeString(tempDir.resolve("blocker"), "a file, not a folder");
        SqliteConnectionFactory database =
                new SqliteConnectionFactory(blocker.resolve("Sonorune").resolve("sonorune.db"));

        assertThatThrownBy(database::open)
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("could not create database directory");
    }

    // --- helpers ---

    private static void insertArtist(SqliteConnectionFactory database, String name)
            throws SQLException {
        try (Connection connection = database.open();
                var insert =
                        connection.prepareStatement(
                                "INSERT INTO artist (name, name_key) VALUES (?, ?)")) {
            insert.setString(1, name);
            insert.setString(2, name.toLowerCase(java.util.Locale.ROOT));
            insert.executeUpdate();
        }
    }

    private static List<String> artistNames(SqliteConnectionFactory database) throws SQLException {
        try (Connection connection = database.open();
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT name FROM artist ORDER BY name")) {
            List<String> names = new java.util.ArrayList<>();
            while (rows.next()) {
                names.add(rows.getString(1));
            }
            return names;
        }
    }

    private static boolean hasColumn(SqliteConnectionFactory database, String table, String column)
            throws SQLException {
        try (Connection connection = database.open();
                var info =
                        connection.prepareStatement(
                                "SELECT 1 FROM pragma_table_info(?) WHERE name = ?")) {
            info.setString(1, table);
            info.setString(2, column);
            try (ResultSet rows = info.executeQuery()) {
                return rows.next();
            }
        }
    }

    private static int tableCount(SqliteConnectionFactory database) {
        try (Connection connection = database.open();
                Statement statement = connection.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT count(*) FROM sqlite_master WHERE type = 'table'")) {
            return rows.next() ? rows.getInt(1) : 0;
        } catch (SQLException e) {
            throw new AssertionError(e);
        }
    }

    private static List<Path> list(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.sorted().toList();
        }
    }
}
