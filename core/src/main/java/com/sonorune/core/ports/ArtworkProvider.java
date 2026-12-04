package com.sonorune.core.ports;

import com.sonorune.core.domain.model.ArtworkImage;
import java.net.URI;
import java.util.Optional;

/**
 * Downloads album artwork (ADR 0010). Fetching only: storing is {@link ArtworkCache}'s job.
 *
 * <p>Implementations decide which URLs they trust (HTTPS, allowlisted hosts) and enforce timeouts
 * and a size limit. Any failure, from an untrusted URL to a network error, an oversized download,
 * or a file that isn't a JPEG or PNG, gives an empty result. The implementation logs why, so the
 * caller only has to handle "no artwork". Methods block on the network: never call them on the
 * JavaFX Application Thread or the webhook thread.
 */
public interface ArtworkProvider {

    /**
     * Downloads the image at {@code url}.
     *
     * @param url where the artwork is, as stored on the track
     * @return the image, or empty if it couldn't or mustn't be downloaded
     */
    Optional<ArtworkImage> download(URI url);
}
