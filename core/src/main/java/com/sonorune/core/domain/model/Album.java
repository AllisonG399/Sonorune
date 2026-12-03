package com.sonorune.core.domain.model;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import java.util.Objects;

/**
 * An album (or single) released by an artist.
 *
 * <p>Two albums are the same album when they belong to the same artist and their {@link #key()
 * keys} are equal. The title alone isn't enough: different artists can each have an album called
 * "Greatest Hits". The {@link #title()} keeps the text as it was first seen, for display.
 *
 * @param id the database ID
 * @param title the display title, with surrounding whitespace removed; never blank
 * @param artistId the artist the album belongs to: the album artist, or the track's artist when the
 *     album artist is unknown
 */
public record Album(AlbumId id, String title, ArtistId artistId) {

    /**
     * Validates the album and trims its title.
     *
     * @throws NullPointerException if {@code id} or {@code artistId} is null
     * @throws InvalidMetadataException if {@code title} is null or blank
     */
    public Album {
        Objects.requireNonNull(id, "album id must not be null");
        Objects.requireNonNull(artistId, "artist id must not be null");
        if (title == null || title.isBlank()) {
            throw new InvalidMetadataException("album title must not be blank");
        }
        title = title.strip();
    }

    /**
     * Returns the key used, together with {@link #artistId()}, to decide whether two album titles
     * refer to the same album.
     *
     * @return the normalized key for {@link #title()}
     */
    public NameKey key() {
        return NameKey.of(title);
    }
}
