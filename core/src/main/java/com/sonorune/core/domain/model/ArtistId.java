package com.sonorune.core.domain.model;

/**
 * The database ID of an {@link Artist}.
 *
 * <p>A separate type (instead of a bare {@code long}) so the compiler stops an artist ID from being
 * passed where a track or album ID is expected.
 *
 * @param value the database row ID; always positive
 */
public record ArtistId(long value) {

    /**
     * Checks that the ID is valid.
     *
     * @throws IllegalArgumentException if {@code value} is zero or negative
     */
    public ArtistId {
        if (value <= 0) {
            throw new IllegalArgumentException("artist id must be greater than 0");
        }
    }

    /**
     * Creates an artist ID.
     *
     * @param id the database row ID
     * @return the artist ID
     * @throws IllegalArgumentException if {@code id} is zero or negative
     */
    public static ArtistId of(long id) {
        return new ArtistId(id);
    }
}
