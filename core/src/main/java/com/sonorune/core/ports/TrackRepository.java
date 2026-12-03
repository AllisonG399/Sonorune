package com.sonorune.core.ports;

import com.sonorune.core.domain.model.ArtistId;
import com.sonorune.core.domain.model.Track;

/**
 * Stores tracks.
 *
 * <p>A track is identified by its artist together with the {@link
 * com.sonorune.core.domain.model.NameKey} of its title. The album is not part of its identity. All
 * methods block while they access storage: never call them on the JavaFX Application Thread.
 */
public interface TrackRepository {

    /**
     * Returns the track by {@code artistId} whose title has the same key as {@code title}, creating
     * it if there is none.
     *
     * <p>A new track has no album, duration, or artwork; set them with {@link #update(Track)}. An
     * existing track is returned unchanged; its stored title keeps the text it was first seen with.
     *
     * @param title the track title as reported; not blank
     * @param artistId the credited artist; must exist
     * @return the existing or newly created track
     * @throws RepositoryException if storage fails, including when {@code artistId} doesn't exist
     */
    Track findOrCreate(String title, ArtistId artistId);

    /**
     * Stores the album, duration, and artwork URL of an existing track.
     *
     * <p>Only those optional values are written. The title and artist identify the track and are
     * never changed. The rule for which album to keep is applied before calling this, with {@link
     * Track#withAlbumIfAbsent(com.sonorune.core.domain.model.AlbumId)}.
     *
     * @param track the track with the values to store; must already exist
     * @throws RepositoryException if storage fails or the track doesn't exist
     */
    void update(Track track);
}
