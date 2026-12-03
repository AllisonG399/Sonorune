package com.sonorune.infrastructure.database.repository;

import com.sonorune.infrastructure.database.configuration.DatabaseMigrator;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import java.nio.file.Path;

/** Creates fresh, migrated SQLite databases for repository integration tests. */
final class TestDatabase {

    private TestDatabase() {}

    /** Returns a factory for a new database in {@code directory}, with the V1 schema applied. */
    static SqliteConnectionFactory migratedIn(Path directory) {
        SqliteConnectionFactory factory =
                new SqliteConnectionFactory(directory.resolve("sonorune.db"));
        new DatabaseMigrator(factory).migrate();
        return factory;
    }

    /** Returns a factory that can never open a database (it points at a directory). */
    static SqliteConnectionFactory broken(Path directory) {
        return new SqliteConnectionFactory(directory);
    }
}
