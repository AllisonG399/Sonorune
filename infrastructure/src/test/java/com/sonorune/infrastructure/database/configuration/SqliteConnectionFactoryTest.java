package com.sonorune.infrastructure.database.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Integration test: opens real SQLite files in a temporary directory, never the user's data. */
class SqliteConnectionFactoryTest {

    @TempDir Path tempDir;

    @Test
    void createsMissingDirectoriesAndTheDatabaseFile() throws SQLException {
        Path databaseFile = tempDir.resolve("nested").resolve("dir").resolve("sonorune.db");
        SqliteConnectionFactory factory = new SqliteConnectionFactory(databaseFile);

        try (Connection connection = factory.open()) {
            assertThat(connection.isValid(1)).isTrue();
        }
        assertThat(databaseFile).exists();
    }

    @Test
    void enablesForeignKeysOnEveryConnection() throws SQLException {
        SqliteConnectionFactory factory = new SqliteConnectionFactory(tempDir.resolve("a.db"));

        for (int i = 0; i < 2; i++) {
            try (Connection connection = factory.open()) {
                assertThat(pragma(connection, "foreign_keys")).isEqualTo(1);
            }
        }
    }

    @Test
    void setsABusyTimeout() throws SQLException {
        SqliteConnectionFactory factory = new SqliteConnectionFactory(tempDir.resolve("a.db"));

        try (Connection connection = factory.open()) {
            assertThat(pragma(connection, "busy_timeout")).isEqualTo(5_000);
        }
    }

    @Test
    void bundledSqliteSupportsStrictTables() throws SQLException {
        // ADR 0006 uses STRICT tables, which need SQLite 3.37 or newer.
        SqliteConnectionFactory factory = new SqliteConnectionFactory(tempDir.resolve("a.db"));

        try (Connection connection = factory.open();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE strict_check (n INTEGER) STRICT");
            assertThatThrownBy(() -> statement.execute("INSERT INTO strict_check VALUES ('text')"))
                    .isInstanceOf(SQLException.class);
        }
    }

    @Test
    void jdbcUrlUsesTheAbsolutePath() {
        SqliteConnectionFactory factory = new SqliteConnectionFactory(Path.of("relative.db"));

        assertThat(factory.jdbcUrl())
                .isEqualTo("jdbc:sqlite:" + Path.of("relative.db").toAbsolutePath());
    }

    private static int pragma(Connection connection, String name) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("PRAGMA " + name)) {
            return result.getInt(1);
        }
    }
}
