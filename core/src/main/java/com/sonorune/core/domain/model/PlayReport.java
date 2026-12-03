package com.sonorune.core.domain.model;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;

/**
 * One completed play as reported from outside Sonorune, before anything is saved.
 *
 * <p>This is the provider-neutral input to event processing: the Web Scrobbler adapter turns each
 * {@code scrobble} into a {@code PlayReport}, and nothing in {@code core} knows Web Scrobbler's
 * field names. It has no IDs, because nothing has been looked up or stored yet.
 *
 * <p>Required values (track title, artist, start time) that are missing reject the play with {@link
 * InvalidMetadataException}. Optional values are cleaned up instead of rejected: text is stripped,
 * blank text becomes absent, and a non-positive duration or an artwork URL that isn't absolute
 * {@code https} becomes absent. So a bad optional value never loses a play.
 *
 * @param trackTitle the track title, stripped; never blank
 * @param artistName the credited artist, stripped; never blank
 * @param albumTitle the album title, if known
 * @param albumArtistName the album artist, if known (Web Scrobbler sends none for YouTube Music)
 * @param duration the track length, if known; always positive
 * @param artworkUrl the artwork URL, if known; always absolute {@code https}
 * @param playedAt when the play started, in whole seconds
 * @param source where the play was detected, for example {@code "youtube-music"}, if known
 */
public record PlayReport(
        String trackTitle,
        String artistName,
        Optional<String> albumTitle,
        Optional<String> albumArtistName,
        Optional<Duration> duration,
        Optional<URI> artworkUrl,
        Instant playedAt,
        Optional<String> source) {

    /**
     * Validates required values and cleans up optional ones.
     *
     * @throws InvalidMetadataException if {@code trackTitle} or {@code artistName} is null or
     *     blank, or {@code playedAt} is null
     * @throws NullPointerException if an {@code Optional} argument is null
     */
    public PlayReport {
        trackTitle = required(trackTitle, "track title");
        artistName = required(artistName, "artist name");
        if (playedAt == null) {
            throw new InvalidMetadataException("play start time must not be missing");
        }
        playedAt = playedAt.truncatedTo(ChronoUnit.SECONDS);

        albumTitle = optionalText(albumTitle, "album title");
        albumArtistName = optionalText(albumArtistName, "album artist name");
        source = optionalText(source, "source");
        duration =
                Objects.requireNonNull(duration, "duration must not be null; use Optional.empty()")
                        .filter(value -> !value.isZero() && !value.isNegative());
        artworkUrl =
                Objects.requireNonNull(
                                artworkUrl, "artwork url must not be null; use Optional.empty()")
                        .filter(ArtworkUrls::isAllowed);
    }

    /**
     * Returns the artist the album belongs to: the album artist if known, otherwise the track's
     * artist.
     *
     * @return the name to use when finding or creating the album's artist
     */
    public String albumOwnerName() {
        return albumArtistName.orElse(artistName);
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new InvalidMetadataException(field + " must not be blank");
        }
        return value.strip();
    }

    private static Optional<String> optionalText(Optional<String> value, String field) {
        Objects.requireNonNull(value, field + " must not be null; use Optional.empty()");
        return value.map(String::strip).filter(text -> !text.isEmpty());
    }
}
