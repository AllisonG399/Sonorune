package com.sonorune.infrastructure.database.configuration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * Opens JDBC connections to Sonorune's SQLite database file.
 *
 * <p>Every connection is configured the same way before it is handed out:
 *
 * <ul>
 *   <li>{@code PRAGMA foreign_keys = ON}: SQLite ignores {@code REFERENCES} constraints unless this
 *       is set, and the setting is per connection, so it must be applied to every one.
 *   <li>{@code PRAGMA busy_timeout = 5000}: if another connection is writing, wait up to 5 seconds
 *       instead of failing immediately with "database is locked". The webhook receiver writes while
 *       the UI reads, so this happens in normal use.
 * </ul>
 *
 * <p>There is no connection pool (ADR 0003): opening a local SQLite file is cheap. Callers close
 * each connection when done, with try-with-resources.
 */
public final class SqliteConnectionFactory {

    private static final int BUSY_TIMEOUT_MILLIS = 5_000;

    private final Path databaseFile;

    /**
     * Creates a factory for the given database file. Nothing is opened or created yet.
     *
     * @param databaseFile the SQLite database file; created on first use if it doesn't exist
     * @throws NullPointerException if {@code databaseFile} is null
     */
    public SqliteConnectionFactory(Path databaseFile) {
        this.databaseFile =
                Objects.requireNonNull(databaseFile, "database file must not be null")
                        .toAbsolutePath();
    }

    /**
     * Opens a new, configured connection. The caller must close it.
     *
     * @return an open connection with foreign keys enforced
     * @throws SQLException if the directory can't be created or the database can't be opened
     */
    public Connection open() throws SQLException {
        createDirectoryIfMissing();
        Connection connection = DriverManager.getConnection(jdbcUrl());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = " + BUSY_TIMEOUT_MILLIS);
        } catch (SQLException e) {
            connection.close(); // don't leak a half-configured connection
            throw e;
        }
        return connection;
    }

    /**
     * Returns the JDBC URL of the database, for tools that open their own connections (Flyway).
     *
     * @return the {@code jdbc:sqlite:} URL
     */
    String jdbcUrl() {
        return "jdbc:sqlite:" + databaseFile;
    }

    /**
     * Creates the database file's directory if it doesn't exist yet.
     *
     * @throws SQLException if the directory can't be created
     */
    void createDirectoryIfMissing() throws SQLException {
        Path directory = databaseFile.getParent();
        if (directory == null) {
            return;
        }
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new SQLException("could not create database directory " + directory, e);
        }
    }
}
