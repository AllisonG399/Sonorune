package com.sonorune.core.domain.model;

import java.net.URI;

/** The rule for which artwork URLs Sonorune will ever download from. Shared by the models. */
final class ArtworkUrls {

    private ArtworkUrls() {}

    /**
     * Returns whether {@code url} may be used for artwork: it must be absolute and use {@code
     * https}, so artwork is never fetched over plain HTTP or from local files.
     */
    static boolean isAllowed(URI url) {
        return url.isAbsolute() && "https".equalsIgnoreCase(url.getScheme());
    }
}
