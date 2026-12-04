package com.sonorune.infrastructure.database.configuration;

import com.sonorune.core.ports.RepositoryException;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Gets the listening history ready at startup, and again later if it wasn't (ADR 0016): checks that
 * the file is intact, backs it up before a schema upgrade, and applies the migrations.
 *
 * <p>It never throws: it reports what it found, so Sonorune can keep receiving plays (as pending
 * plays, ADR 0015) even when the history can't be used.
 */
public final class DatabaseSetup {

    private static final Logger LOG = LoggerFactory.getLogger(DatabaseSetup.class);
    private static final int SQLITE_CORRUPT = 11;
    private static final int SQLITE_NOTADB = 26;
    private static final int MAX_PROBLEMS_REPORTED = 5;

    private final SqliteConnectionFactory database;
    private final DatabaseMigrator migrator;
    private final DatabaseBackup backup;

    /**
     * Creates the setup.
     *
     * @param database the database
     * @param migrator applies the schema migrations
     * @param backup copies the database before an upgrade
     * @throws NullPointerException if an argument is null
     */
    public DatabaseSetup(
            SqliteConnectionFactory database, DatabaseMigrator migrator, DatabaseBackup backup) {
        this.database = Objects.requireNonNull(database, "database must not be null");
        this.migrator = Objects.requireNonNull(migrator, "migrator must not be null");
        this.backup = Objects.requireNonNull(backup, "backup must not be null");
    }

    /**
     * Checks, backs up if needed, and migrates the database.
     *
     * @return {@link DatabaseStatus#READY}, or what is wrong
     */
    public DatabaseStatus prepare() {
        DatabaseStatus integrity = checkIntegrity();
        if (!integrity.isReady()) {
            return integrity;
        }
        try {
            if (migrator.wouldUpgradeExistingData()) {
                backup.backUp("before-upgrade"); // no upgrade without a copy to go back to
            }
            migrator.migrate();
        } catch (RepositoryException e) {
            LOG.error("The listening history couldn't be upgraded", e);
            return new DatabaseStatus(DatabaseStatus.State.UNAVAILABLE, describe(e));
        }
        return DatabaseStatus.READY;
    }

    private DatabaseStatus checkIntegrity() {
        if (Files.notExists(database.databaseFile())) {
            return DatabaseStatus.READY; // a new history: nothing to check yet
        }
        List<String> problems = new ArrayList<>();
        try (Connection connection = database.openForMaintenance();
                Statement statement = connection.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "PRAGMA quick_check(" + MAX_PROBLEMS_REPORTED + ")")) {
            while (rows.next()) {
                problems.add(rows.getString(1));
            }
        } catch (SQLException e) {
            if (isDamage(e)) {
                LOG.error("The listening history is damaged", e);
                return new DatabaseStatus(DatabaseStatus.State.DAMAGED, describe(e));
            }
            LOG.error("The listening history can't be opened", e);
            return new DatabaseStatus(DatabaseStatus.State.UNAVAILABLE, describe(e));
        }
        if (problems.equals(List.of("ok"))) {
            return DatabaseStatus.READY;
        }
        LOG.error("The listening history failed SQLite's integrity check: {}", problems);
        return new DatabaseStatus(DatabaseStatus.State.DAMAGED, String.join("; ", problems));
    }

    private static boolean isDamage(SQLException e) {
        int code = e.getErrorCode() & 0xff; // the primary result code, without extended bits
        String message = String.valueOf(e.getMessage());
        return code == SQLITE_CORRUPT
                || code == SQLITE_NOTADB
                || message.contains("not a database")
                || message.contains("malformed");
    }

    private static String describe(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }
}
