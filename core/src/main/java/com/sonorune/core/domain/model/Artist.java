package com.sonorune.core.domain.model;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import java.util.Objects;

/**
 * A performing artist, as credited on a track.
 *
 * <p>A credit with several performers, such as {@code "NF & mgk"}, is one artist: the credit is
 * stored exactly as received and never split.
 *
 * <p>Two artists are the same artist when their {@link #key() keys} are equal. The {@link #name()}
 * keeps the text as it was first seen, for display.
 *
 * @param id the database ID
 * @param name the display name, with surrounding whitespace removed; never blank
 */
public record Artist(ArtistId id, String name) {

    /**
     * Validates the artist and trims its name.
     *
     * @throws NullPointerException if {@code id} is null
     * @throws InvalidMetadataException if {@code name} is null or blank
     */
    public Artist {
        Objects.requireNonNull(id, "artist id must not be null");
        if (name == null || name.isBlank()) {
            throw new InvalidMetadataException("artist name must not be blank");
        }
        name = name.strip();
    }

    /**
     * Returns the key used to decide whether two artist names refer to the same artist.
     *
     * @return the normalized key for {@link #name()}
     */
    public NameKey key() {
        return NameKey.of(name);
    }
}
