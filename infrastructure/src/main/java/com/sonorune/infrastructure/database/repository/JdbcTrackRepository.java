package com.sonorune.infrastructure.database.repository;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.AlbumId;
import com.sonorune.core.domain.model.ArtistId;
import com.sonorune.core.domain.model.NameKey;
import com.sonorune.core.domain.model.Track;
import com.sonorune.core.domain.model.TrackId;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.core.ports.TrackRepository;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import java.net.URI;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Objects;

/** {@link TrackRepository} backed by the {@code track} table (ADR 0006). */
public final class JdbcTrackRepository implements TrackRepository {

    private static final String INSERT_IF_ABSENT =
            "INSERT INTO track (artist_id, title, title_key) VALUES (?, ?, ?)"
                    + " ON CONFLICT (artist_id, title_key) DO NOTHING";
    private static final String SELECT_BY_IDENTITY =
            "SELECT id, title, artist_id, album_id, duration_seconds, artwork_url FROM track"
                    + " WHERE artist_id = ? AND title_key = ?";
    // Only the optional values change; title and artist identify the track and never change.
    private static final String UPDATE_OPTIONAL_VALUES =
            "UPDATE track SET album_id = ?, duration_seconds = ?, artwork_url = ? WHERE id = ?";

    private final SqliteConnectionFactory connections;

    /**
     * Creates the repository.
     *
     * @param connections opens connections to a migrated database
     * @throws NullPointerException if {@code connections} is null
     */
    public JdbcTrackRepository(SqliteConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections must not be null");
    }

    /**
     * {@inheritDoc}
     *
     * @throws InvalidMetadataException if {@code title} is null or blank
     * @throws NullPointerException if {@code artistId} is null
     */
    @Override
    public Track findOrCreate(String title, ArtistId artistId) {
        String displayTitle = JdbcSupport.requireText(title, "track title");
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
                        throw new RepositoryException("track vanished after insert: " + key);
                    }
                    return toTrack(row);
                }
            }
        } catch (SQLException e) {
            throw new RepositoryException("could not find or create track", e);
        }
    }

    /**
     * {@inheritDoc}
     *
     * @throws NullPointerException if {@code track} is null
     */
    @Override
    public void update(Track track) {
        Objects.requireNonNull(track, "track must not be null");
        try (Connection connection = connections.open();
                PreparedStatement update = connection.prepareStatement(UPDATE_OPTIONAL_VALUES)) {
            JdbcSupport.setOptionalLong(update, 1, track.albumId().map(AlbumId::value));
            JdbcSupport.setOptionalLong(update, 2, track.duration().map(Duration::getSeconds));
            JdbcSupport.setOptionalText(update, 3, track.artworkUrl().map(URI::toString));
            update.setLong(4, track.id().value());
            if (update.executeUpdate() == 0) {
                throw new RepositoryException("track " + track.id().value() + " does not exist");
            }
        } catch (SQLException e) {
            throw new RepositoryException("could not update track " + track.id().value(), e);
        }
    }

    private static Track toTrack(ResultSet row) throws SQLException {
        return new Track(
                TrackId.of(row.getLong("id")),
                row.getString("title"),
                ArtistId.of(row.getLong("artist_id")),
                JdbcSupport.optionalLong(row, "album_id").map(AlbumId::of),
                JdbcSupport.optionalLong(row, "duration_seconds").map(Duration::ofSeconds),
                JdbcSupport.optionalText(row, "artwork_url").map(URI::create));
    }
}
