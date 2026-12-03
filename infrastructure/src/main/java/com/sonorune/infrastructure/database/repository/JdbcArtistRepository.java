package com.sonorune.infrastructure.database.repository;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.Artist;
import com.sonorune.core.domain.model.ArtistId;
import com.sonorune.core.domain.model.NameKey;
import com.sonorune.core.ports.ArtistRepository;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;

/** {@link ArtistRepository} backed by the {@code artist} table (ADR 0006). */
public final class JdbcArtistRepository implements ArtistRepository {

    // Inserting does nothing if an artist with this key exists, so the first-seen name is kept.
    // Two callers racing on the same new name still end up with one row (UNIQUE name_key).
    private static final String INSERT_IF_ABSENT =
            "INSERT INTO artist (name, name_key) VALUES (?, ?) ON CONFLICT (name_key) DO NOTHING";
    private static final String SELECT_BY_KEY = "SELECT id, name FROM artist WHERE name_key = ?";

    private final SqliteConnectionFactory connections;

    /**
     * Creates the repository.
     *
     * @param connections opens connections to a migrated database
     * @throws NullPointerException if {@code connections} is null
     */
    public JdbcArtistRepository(SqliteConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections must not be null");
    }

    /**
     * {@inheritDoc}
     *
     * @throws InvalidMetadataException if {@code name} is null or blank
     */
    @Override
    public Artist findOrCreate(String name) {
        String displayName = JdbcSupport.requireText(name, "artist name");
        String key = NameKey.of(displayName).value();
        try (Connection connection = connections.open()) {
            try (PreparedStatement insert = connection.prepareStatement(INSERT_IF_ABSENT)) {
                insert.setString(1, displayName);
                insert.setString(2, key);
                insert.executeUpdate();
            }
            try (PreparedStatement select = connection.prepareStatement(SELECT_BY_KEY)) {
                select.setString(1, key);
                try (ResultSet row = select.executeQuery()) {
                    if (!row.next()) {
                        throw new RepositoryException("artist vanished after insert: " + key);
                    }
                    return new Artist(ArtistId.of(row.getLong("id")), row.getString("name"));
                }
            }
        } catch (SQLException e) {
            throw new RepositoryException("could not find or create artist", e);
        }
    }
}
