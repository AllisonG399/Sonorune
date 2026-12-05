package com.sonorune.core.domain.model;

/**
 * The database ID of an {@link Album}.
 *
 * <p>A separate type (instead of a bare {@code long}) so the compiler stops an album ID from being
 * passed where a track or artist ID is expected.
 *
 * @param value the database row ID; always positive
 */
public record AlbumId(long value) {

    /**
     * Checks that the ID is valid.
     *
     * @throws IllegalArgumentException if {@code value} is zero or negative
     */
    public AlbumId {
        if (value <= 0) {
            throw new IllegalArgumentException("album id must be greater than 0");
        }
    }

    /**
     * Creates an album ID.
     *
     * @param id the database row ID
     * @return the album ID
     * @throws IllegalArgumentException if {@code id} is zero or negative
     */
    public static AlbumId of(long id) {
        return new AlbumId(id);
    }
}
