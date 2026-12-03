package com.sonorune.core.ports;

import com.sonorune.core.domain.model.Artist;

/**
 * Stores artists.
 *
 * <p>Artists are matched by {@link com.sonorune.core.domain.model.NameKey}, so there is at most one
 * artist per key. All methods block while they access storage: never call them on the JavaFX
 * Application Thread.
 */
public interface ArtistRepository {

    /**
     * Returns the artist whose name has the same key as {@code name}, creating it if there is none.
     *
     * <p>An existing artist is returned unchanged: its stored name keeps the text it was first seen
     * with, even if {@code name} is written differently (for example {@code "HALSEY"} when {@code
     * "Halsey"} is stored). Calling this twice with matching names returns the same artist.
     *
     * @param name the artist name as reported; not blank
     * @return the existing or newly created artist
     * @throws RepositoryException if storage fails
     */
    Artist findOrCreate(String name);
}
