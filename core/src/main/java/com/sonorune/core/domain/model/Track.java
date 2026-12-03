package com.sonorune.core.domain.model;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import java.net.URI;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * A song by an artist. A track is played many times; each play is a separate {@link
 * ListeningEvent}.
 *
 * <p>Two tracks are the same track when they have the same artist and their {@link #key() keys} are
 * equal. The album is deliberately <em>not</em> part of a track's identity, because the album
 * reported for one song can change between plays. A track keeps the first album it is seen with
 * (see {@link #withAlbumIfAbsent(AlbumId)}).
 *
 * <p>Optional values are never null: an absent value is {@link Optional#empty()}. Callers turn
 * invalid optional input (a negative duration, a non-HTTPS artwork URL) into an absent value before
 * creating a track, so a bad optional value never causes a play to be rejected.
 *
 * @param id the database ID
 * @param title the display title, with surrounding whitespace removed; never blank
 * @param artistId the credited artist
 * @param albumId the album, if known
 * @param duration the length of the track, if known; always positive
 * @param artworkUrl where to download the artwork, if known; always an absolute {@code https} URL
 */
public record Track(
        TrackId id,
        String title,
        ArtistId artistId,
        Optional<AlbumId> albumId,
        Optional<Duration> duration,
        Optional<URI> artworkUrl) {

    /**
     * Validates the track and trims its title.
     *
     * @throws NullPointerException if any argument other than {@code title} is null
     * @throws InvalidMetadataException if {@code title} is null or blank
     * @throws IllegalArgumentException if {@code duration} is zero or negative, or {@code
     *     artworkUrl} is not an absolute {@code https} URL
     */
    public Track {
        Objects.requireNonNull(id, "track id must not be null");
        Objects.requireNonNull(artistId, "artist id must not be null");
        Objects.requireNonNull(albumId, "album id must not be null; use Optional.empty()");
        Objects.requireNonNull(duration, "duration must not be null; use Optional.empty()");
        Objects.requireNonNull(artworkUrl, "artwork url must not be null; use Optional.empty()");
        if (title == null || title.isBlank()) {
            throw new InvalidMetadataException("track title must not be blank");
        }
        title = title.strip();
        duration.ifPresent(Track::requirePositive);
        artworkUrl.ifPresent(Track::requireHttps);
    }

    /**
     * Creates a track with no album, duration, or artwork.
     *
     * @param id the database ID
     * @param title the display title
     * @param artistId the credited artist
     * @return the track
     * @throws NullPointerException if {@code id} or {@code artistId} is null
     * @throws InvalidMetadataException if {@code title} is null or blank
     */
    public static Track of(TrackId id, String title, ArtistId artistId) {
        return new Track(id, title, artistId, Optional.empty(), Optional.empty(), Optional.empty());
    }

    /**
     * Returns the key used, together with {@link #artistId()}, to decide whether two track titles
     * refer to the same track.
     *
     * @return the normalized key for {@link #title()}
     */
    public NameKey key() {
        return NameKey.of(title);
    }

    /**
     * Applies the "first non-empty album wins" rule.
     *
     * <p>Records are immutable, so this never changes this track: it returns a new track with the
     * album set if this track has none yet, or this same track if it already has one.
     *
     * @param album the album seen in the latest play
     * @return a track with an album; this track if its album was already known
     * @throws NullPointerException if {@code album} is null
     */
    public Track withAlbumIfAbsent(AlbumId album) {
        Objects.requireNonNull(album, "album id must not be null");
        if (albumId.isPresent()) {
            return this;
        }
        return new Track(id, title, artistId, Optional.of(album), duration, artworkUrl);
    }

    private static void requirePositive(Duration value) {
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("duration must be positive, was " + value);
        }
    }

    private static void requireHttps(URI value) {
        if (!value.isAbsolute() || !"https".equalsIgnoreCase(value.getScheme())) {
            throw new IllegalArgumentException("artwork url must be an absolute https URL");
        }
    }
}
