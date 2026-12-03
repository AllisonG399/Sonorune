package com.sonorune.core.ports;

import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.domain.model.TrackId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Stores listening events (plays) and reads the listening history.
 *
 * <p>A play is identified by its track and start time, which is how duplicate deliveries of the
 * same play are recognized. All methods block while they access storage: never call them on the
 * JavaFX Application Thread.
 */
public interface ListeningEventRepository {

    /**
     * Saves a play unless the same play is already stored.
     *
     * <p>"The same play" means the same track and the same {@code playedAt}. A repeat play of a
     * track has a different start time, so it is saved as a new event. The check and the insert
     * happen atomically, so two deliveries of one play arriving at the same moment still store it
     * only once.
     *
     * @param trackId the track that was played; must exist
     * @param playedAt when the play started; stored in whole seconds
     * @param source where the play was detected, if known
     * @return {@code true} if the play was saved, {@code false} if it was already stored
     * @throws RepositoryException if storage fails, including when {@code trackId} doesn't exist
     */
    boolean saveIfAbsent(TrackId trackId, Instant playedAt, Optional<String> source);

    /**
     * Returns the most recent plays, newest first.
     *
     * <p>Plays are ordered by when they started ({@code playedAt}), not by when they were received,
     * because events can arrive out of order. Plays with the same start time are ordered newest
     * saved first.
     *
     * @param limit the maximum number of plays to return; positive
     * @return up to {@code limit} plays, newest first; empty if there is no history
     * @throws IllegalArgumentException if {@code limit} is zero or negative
     * @throws RepositoryException if storage fails
     */
    List<RecentPlay> findMostRecent(int limit);
}
