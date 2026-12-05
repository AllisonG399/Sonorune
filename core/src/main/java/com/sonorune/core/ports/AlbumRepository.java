package com.sonorune.core.ports;

import com.sonorune.core.domain.model.Album;
import com.sonorune.core.domain.model.ArtistId;

/**
 * Stores albums.
 *
 * <p>An album is identified by its artist together with the {@link
 * com.sonorune.core.domain.model.NameKey} of its title, so two artists can each have an album with
 * the same title. All methods block while they access storage: never call them on the JavaFX
 * Application Thread.
 */
public interface AlbumRepository {

    /**
     * Returns the album by {@code artistId} whose title has the same key as {@code title}, creating
     * it if there is none.
     *
     * <p>An existing album is returned unchanged; its stored title keeps the text it was first seen
     * with.
     *
     * @param title the album title as reported; not blank
     * @param artistId the artist the album belongs to (see {@link
     *     com.sonorune.core.domain.model.PlayReport#albumOwnerName()}); must exist
     * @return the existing or newly created album
     * @throws RepositoryException if storage fails, including when {@code artistId} doesn't exist
     */
    Album findOrCreate(String title, ArtistId artistId);
}
