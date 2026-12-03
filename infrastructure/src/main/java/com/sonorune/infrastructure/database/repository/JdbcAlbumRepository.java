package com.sonorune.infrastructure.database.repository;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.Album;
import com.sonorune.core.domain.model.AlbumId;
import com.sonorune.core.domain.model.ArtistId;
import com.sonorune.core.domain.model.NameKey;
import com.sonorune.core.ports.AlbumRepository;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;

/** {@link AlbumRepository} backed by the {@code album} table (ADR 0006). */
public final class JdbcAlbumRepository implements AlbumRepository {

    private static final String INSERT_IF_ABSENT =
            "INSERT INTO album (artist_id, title, title_key) VALUES (?, ?, ?)"
                    + " ON CONFLICT (artist_id, title_key) DO NOTHING";
    private static final String SELECT_BY_IDENTITY =
            "SELECT id, title, artist_id FROM album WHERE artist_id = ? AND title_key = ?";

    private final SqliteConnectionFactory connections;

    /**
     * Creates the repository.
     *
     * @param connections opens connections to a migrated database
     * @throws NullPointerException if {@code connections} is null
     */
    public JdbcAlbumRepository(SqliteConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections must not be null");
    }

    /**
     * {@inheritDoc}
     *
     * @throws InvalidMetadataException if {@code title} is null or blank
     * @throws NullPointerException if {@code artistId} is null
     */
    @Override
    public Album findOrCreate(String title, ArtistId artistId) {
        String displayTitle = JdbcSupport.requireText(title, "album title");
        Objects.requireNonNull(artistId, "artist id must not be null");
        String key = NameKey.of(displayTitle).value();
        try (Connection connection = connections.open()) {
            try (PreparedStatement insert = connection.prepareStatement(INSERT_IF_ABSENT)) {
                insert.setLong(1, artistId.value());
                insert.setString(2, displayTitle);
                insert.setString(3, key);
                insert.executeUpdate();
            }
            try (PreparedStatement select = connection.prepareStatement(SELECT_BY_IDENTITY)) {
                select.setLong(1, artistId.value());
                select.setString(2, key);
                try (ResultSet row = select.executeQuery()) {
                    if (!row.next()) {
                        throw new RepositoryException("album vanished after insert: " + key);
                    }
                    return new Album(
                            AlbumId.of(row.getLong("id")),
                            row.getString("title"),
                            ArtistId.of(row.getLong("artist_id")));
                }
            }
        } catch (SQLException e) {
            throw new RepositoryException("could not find or create album", e);
        }
    }
}
