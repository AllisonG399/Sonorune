package com.sonorune.core.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;

/**
 * One play of a {@link Track}: the record of a song being listened to at a particular time.
 *
 * <p>Playing the same song five times gives one track and five listening events. A listening event
 * is identified by its track and {@link #playedAt()} together: a repeat play has a new start time,
 * while a duplicate delivery of the same play has the same one. Its fields never change after it is
 * created.
 *
 * @param id the database ID
 * @param trackId the track that was played
 * @param playedAt when the play started (Web Scrobbler's {@code metadata.startTimestamp}), in whole
 *     seconds; history is ordered by this, not by when the event arrived
 * @param source where the play was detected, for example {@code "youtube-music"}, if known; never
 *     blank
 */
public record ListeningEvent(
        ListeningEventId id, TrackId trackId, Instant playedAt, Optional<String> source) {

    /**
     * Validates the event, drops any fraction of a second from {@code playedAt}, and turns a blank
     * source into an absent one.
     *
     * @throws NullPointerException if any argument is null
     */
    public ListeningEvent {
        Objects.requireNonNull(id, "listening event id must not be null");
        Objects.requireNonNull(trackId, "track id must not be null");
        Objects.requireNonNull(playedAt, "played at must not be null");
        Objects.requireNonNull(source, "source must not be null; use Optional.empty()");
        playedAt = playedAt.truncatedTo(ChronoUnit.SECONDS);
        source = source.map(String::strip).filter(text -> !text.isEmpty());
    }
}
