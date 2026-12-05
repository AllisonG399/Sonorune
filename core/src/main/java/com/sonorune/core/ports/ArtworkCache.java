package com.sonorune.core.ports;

import com.sonorune.core.domain.model.ArtworkImage;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Stores downloaded album artwork on this computer, one file per artwork URL (ADR 0010). Storing
 * only: downloading is {@link ArtworkProvider}'s job.
 *
 * <p>Every cover is kept. Deleting the cache is always safe, because covers are downloaded again on
 * demand. Methods touch the disk: never call them on the JavaFX Application Thread.
 */
public interface ArtworkCache {

    /**
     * Returns the cached file for {@code url}, if it was stored before.
     *
     * @param url the artwork URL
     * @return the image file, or empty if it isn't cached
     * @throws UncheckedIOException if the cache can't be read
     */
    Optional<Path> find(URI url);

    /**
     * Stores {@code image} as the artwork for {@code url}, replacing any earlier file. The write is
     * atomic: a crash never leaves a half-written file.
     *
     * @param url the artwork URL the image was downloaded from
     * @param image the image
     * @return the stored file
     * @throws UncheckedIOException if the file can't be written
     */
    Path store(URI url, ArtworkImage image);
}
