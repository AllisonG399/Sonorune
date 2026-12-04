package com.sonorune.infrastructure.database.configuration;

import com.sonorune.core.ports.RepositoryException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Copies the listening history into the {@code backups} folder before a schema upgrade (ADR 0016),
 * so a failed or faulty upgrade can't cost years of history.
 *
 * <p>The copy is made with SQLite's {@code VACUUM INTO}, which writes a consistent, compact copy
 * even while the database is in use. Only the newest {@value #KEEP} backups are kept.
 */
public final class DatabaseBackup {

    /** How many backups are kept; older ones are deleted. */
    public static final int KEEP = 3;

    private static final Logger LOG = LoggerFactory.getLogger(DatabaseBackup.class);
    private static final String PREFIX = "sonorune-";
    private static final String SUFFIX = ".db";
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private final SqliteConnectionFactory database;
    private final Path backupDirectory;
    private final Clock clock;

    /**
     * Creates a backup helper.
     *
     * @param database the database to copy
     * @param backupDirectory where backups go; created when needed
     * @param clock tells the time for the file names
     * @throws NullPointerException if an argument is null
     */
    public DatabaseBackup(SqliteConnectionFactory database, Path backupDirectory, Clock clock) {
        this.database = Objects.requireNonNull(database, "database must not be null");
        this.backupDirectory =
                Objects.requireNonNull(backupDirectory, "backup directory must not be null")
                        .toAbsolutePath();
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Copies the database, then deletes all but the newest {@value #KEEP} backups.
     *
     * @param label why, for the file name, for example {@code before-upgrade}
     * @return the new backup file
     * @throws RepositoryException if the copy can't be made
     */
    public Path backUp(String label) {
        Objects.requireNonNull(label, "label must not be null");
        Path target =
                backupDirectory.resolve(
                        PREFIX + STAMP.format(clock.instant()) + "-" + label + SUFFIX);
        try {
            Files.createDirectories(backupDirectory);
            Files.deleteIfExists(target); // VACUUM INTO refuses an existing file
            try (Connection connection = database.openForMaintenance();
                    PreparedStatement vacuum = connection.prepareStatement("VACUUM INTO ?")) {
                vacuum.setString(1, target.toString());
                vacuum.execute();
            }
        } catch (IOException | SQLException e) {
            throw new RepositoryException("could not back up the listening history", e);
        }
        LOG.info("Backed up the listening history to {}", target.getFileName());
        deleteOldBackups();
        return target;
    }

    private void deleteOldBackups() {
        try (Stream<Path> files = Files.list(backupDirectory)) {
            List<Path> backups =
                    files.filter(this::isBackup)
                            .sorted() // the timestamp in the name sorts oldest first
                            .toList();
            for (Path old : backups.subList(0, Math.max(0, backups.size() - KEEP))) {
                Files.deleteIfExists(old);
                LOG.info("Deleted the old backup {}", old.getFileName());
            }
        } catch (IOException e) {
            LOG.warn("Couldn't delete old backups in {}", backupDirectory, e);
        }
    }

    private boolean isBackup(Path file) {
        String name = String.valueOf(file.getFileName());
        return name.startsWith(PREFIX) && name.endsWith(SUFFIX) && Files.isRegularFile(file);
    }
}
