package com.sonorune.core.domain.model;

import java.net.URI;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * One row of the "recently played" list: everything the UI shows for a single play, already put
 * together.
 *
 * <p>This is a read model. The repository fills it with one query that joins the listening event
 * with its track, artist, and album, so the UI never loads or combines entities itself and never
 * needs to know about IDs.
 *
 * @param playedAt when the play started
 * @param trackTitle the track title, as first seen
 * @param artistName the artist name, as first seen
 * @param albumTitle the album title, if known
 * @param artworkUrl the artwork URL, if known
 */
public record RecentPlay(
        Instant playedAt,
        String trackTitle,
        String artistName,
        Optional<String> albumTitle,
        Optional<URI> artworkUrl) {

    /**
     * Validates the row.
     *
     * @throws NullPointerException if any argument is null
     * @throws IllegalArgumentException if {@code trackTitle} or {@code artistName} is blank
     */
    public RecentPlay {
        Objects.requireNonNull(playedAt, "played at must not be null");
        Objects.requireNonNull(trackTitle, "track title must not be null");
        Objects.requireNonNull(artistName, "artist name must not be null");
        Objects.requireNonNull(albumTitle, "album title must not be null; use Optional.empty()");
        Objects.requireNonNull(artworkUrl, "artwork url must not be null; use Optional.empty()");
        if (trackTitle.isBlank() || artistName.isBlank()) {
            throw new IllegalArgumentException("track title and artist name must not be blank");
        }
    }
}
