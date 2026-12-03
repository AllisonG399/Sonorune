package com.sonorune.infrastructure.database.repository;

import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.domain.model.TrackId;
import com.sonorune.core.ports.ListeningEventRepository;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import java.net.URI;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * {@link ListeningEventRepository} backed by the {@code listening_event} table (ADR 0006).
 *
 * <p>{@code received_at} is taken from the injected {@link Clock} rather than {@code
 * Instant.now()}, so tests can control it.
 */
public final class JdbcListeningEventRepository implements ListeningEventRepository {

    // The UNIQUE (track_id, played_at) constraint makes this the whole dedup: a duplicate
    // delivery inserts 0 rows, atomically, even when two arrive at the same moment.
    private static final String INSERT_IF_ABSENT =
            "INSERT INTO listening_event (track_id, played_at, source, received_at)"
                    + " VALUES (?, ?, ?, ?) ON CONFLICT (track_id, played_at) DO NOTHING";

    // LEFT JOIN on album: a track without an album must still appear (album_title is NULL).
    // The ORDER BY matches the listening_event_recent index, so no sorting is needed.
    static final String RECENT_PLAYS =
            "SELECT e.played_at, t.title AS track_title, a.name AS artist_name,"
                    + " al.title AS album_title, t.artwork_url"
                    + " FROM listening_event e"
                    + " JOIN track t ON t.id = e.track_id"
                    + " JOIN artist a ON a.id = t.artist_id"
                    + " LEFT JOIN album al ON al.id = t.album_id"
                    + " ORDER BY e.played_at DESC, e.id DESC"
                    + " LIMIT ?";

    private final SqliteConnectionFactory connections;
    private final Clock clock;

    /**
     * Creates the repository.
     *
     * @param connections opens connections to a migrated database
     * @param clock tells the time a play is saved ({@code received_at})
     * @throws NullPointerException if any argument is null
     */
    public JdbcListeningEventRepository(SqliteConnectionFactory connections, Clock clock) {
        this.connections = Objects.requireNonNull(connections, "connections must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * {@inheritDoc}
     *
     * <p>A blank {@code source} is stored as absent.
     *
     * @throws NullPointerException if any argument is null
     */
    @Override
    public boolean saveIfAbsent(TrackId trackId, Instant playedAt, Optional<String> source) {
        Objects.requireNonNull(trackId, "track id must not be null");
        Objects.requireNonNull(playedAt, "played at must not be null");
        Objects.requireNonNull(source, "source must not be null; use Optional.empty()");
        try (Connection connection = connections.open();
                PreparedStatement insert = connection.prepareStatement(INSERT_IF_ABSENT)) {
            insert.setLong(1, trackId.value());
            insert.setLong(2, playedAt.getEpochSecond()); // whole seconds (ADR 0006)
            JdbcSupport.setOptionalText(
                    insert, 3, source.map(String::strip).filter(text -> !text.isEmpty()));
            insert.setLong(4, clock.instant().getEpochSecond());
            return insert.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new RepositoryException(
                    "could not save listening event for track " + trackId.value(), e);
        }
    }

    /** {@inheritDoc} */
    @Override
    public List<RecentPlay> findMostRecent(int limit) {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive, was " + limit);
        }
        try (Connection connection = connections.open();
                PreparedStatement select = connection.prepareStatement(RECENT_PLAYS)) {
            select.setInt(1, limit);
            List<RecentPlay> plays = new ArrayList<>(limit);
            try (ResultSet row = select.executeQuery()) {
                while (row.next()) {
                    plays.add(toRecentPlay(row));
                }
            }
            return List.copyOf(plays);
        } catch (SQLException e) {
            throw new RepositoryException("could not read recent plays", e);
        }
    }

    private static RecentPlay toRecentPlay(ResultSet row) throws SQLException {
        return new RecentPlay(
                Instant.ofEpochSecond(row.getLong("played_at")),
                row.getString("track_title"),
                row.getString("artist_name"),
                JdbcSupport.optionalText(row, "album_title"),
                JdbcSupport.optionalText(row, "artwork_url").map(URI::create));
    }
}
