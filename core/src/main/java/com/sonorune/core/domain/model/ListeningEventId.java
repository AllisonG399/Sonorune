package com.sonorune.core.domain.model;

/**
 * The database ID of a {@link ListeningEvent}.
 *
 * <p>A separate type (instead of a bare {@code long}) so the compiler stops a listening event ID
 * from being passed where a track or album ID is expected.
 *
 * @param value the database row ID; always positive
 */
public record ListeningEventId(long value) {

    /**
     * Checks that the ID is valid.
     *
     * @throws IllegalArgumentException if {@code value} is zero or negative
     */
    public ListeningEventId {
        if (value <= 0) {
            throw new IllegalArgumentException("listening event id must be greater than 0");
        }
    }

    /**
     * Creates a listening event ID.
     *
     * @param id the database row ID
     * @return the listening event ID
     * @throws IllegalArgumentException if {@code id} is zero or negative
     */
    public static ListeningEventId of(long id) {
        return new ListeningEventId(id);
    }
}
