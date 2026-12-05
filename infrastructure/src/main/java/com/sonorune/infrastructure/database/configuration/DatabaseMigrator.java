package com.sonorune.infrastructure.database.configuration;

import com.sonorune.core.ports.RepositoryException;
import java.sql.SQLException;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationInfoService;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Brings the database schema up to date by running the Flyway migrations in {@code
 * src/main/resources/db/migration} (ADR 0003, ADR 0006).
 *
 * <p>Flyway records every applied migration in its own {@code flyway_schema_history} table, so
 * running this on every start is safe: migrations that were already applied are skipped, and only
 * new ones run. An applied migration file must never be edited; Flyway detects the changed checksum
 * and refuses to start.
 */
public final class DatabaseMigrator {

    private static final Logger LOG = LoggerFactory.getLogger(DatabaseMigrator.class);
    private static final String MIGRATIONS = "classpath:db/migration";

    private final SqliteConnectionFactory connectionFactory;
    private final String[] locations;

    /**
     * Creates a migrator for the database that {@code connectionFactory} opens.
     *
     * @param connectionFactory the factory for the database to migrate
     * @throws NullPointerException if {@code connectionFactory} is null
     */
    public DatabaseMigrator(SqliteConnectionFactory connectionFactory) {
        this(connectionFactory, MIGRATIONS);
    }

    /**
     * Creates a migrator with other migration locations; for tests that need a later version.
     *
     * @param connectionFactory the factory for the database to migrate
     * @param locations Flyway locations, for example {@code classpath:db/migration}
     */
    DatabaseMigrator(SqliteConnectionFactory connectionFactory, String... locations) {
        this.connectionFactory =
                Objects.requireNonNull(connectionFactory, "connection factory must not be null");
        this.locations = locations.clone();
    }

    /**
     * Tells whether migrating would change a database that already holds a schema: the moment to
     * make a backup first (ADR 0016). A new, empty database needs no backup.
     *
     * @return true if migrations are pending and at least one was applied before
     * @throws RepositoryException if the database can't be read
     */
    public boolean wouldUpgradeExistingData() {
        try {
            connectionFactory.createDirectoryIfMissing();
            MigrationInfoService info = flyway().info();
            return info.pending().length > 0 && info.applied().length > 0;
        } catch (FlywayException | SQLException e) {
            throw new RepositoryException("could not read the database's schema version", e);
        }
    }

    private Flyway flyway() {
        return Flyway.configure()
                .dataSource(connectionFactory.jdbcUrl(), null, null)
                .locations(locations)
                // Fail loudly on mistakes instead of silently skipping files,
                // for example "V2_add_column.sql" with only one underscore.
                .validateMigrationNaming(true)
                .failOnMissingLocations(true)
                .load();
    }

    /**
     * Applies all pending migrations.
     *
     * @return the number of migrations applied by this call; 0 if the schema was already current
     * @throws RepositoryException if a migration fails or the database can't be opened
     */
    public int migrate() {
        try {
            connectionFactory.createDirectoryIfMissing();
            MigrateResult result = flyway().migrate();
            // Flyway only reports a target version when it applied something.
            if (result.migrationsExecuted == 0) {
                LOG.info("Database schema is up to date");
            } else {
                LOG.info(
                        "Database schema migrated to version {} ({} migration(s) applied)",
                        result.targetSchemaVersion,
                        result.migrationsExecuted);
            }
            return result.migrationsExecuted;
        } catch (FlywayException | SQLException e) {
            throw new RepositoryException("could not migrate the database", e);
        }
    }
}
