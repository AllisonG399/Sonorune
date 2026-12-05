package com.sonorune.core.domain.model;

/**
 * The database ID of a {@link Track}.
 *
 * <p>A separate type (instead of a bare {@code long}) so the compiler stops a track ID from being
 * passed where an artist ID or album ID is expected.
 *
 * @param value the database row ID; always positive
 */
public record TrackId(long value) {

    /**
     * Checks that the ID is valid.
     *
     * @throws IllegalArgumentException if {@code value} is zero or negative
     */
    public TrackId {
        if (value <= 0) {
            throw new IllegalArgumentException("track id must be greater than 0");
        }
    }

    /**
     * Creates a track ID.
     *
     * @param id the database row ID
     * @return the track ID
     * @throws IllegalArgumentException if {@code id} is zero or negative
     */
    public static TrackId of(long id) {
        return new TrackId(id);
    }
}
