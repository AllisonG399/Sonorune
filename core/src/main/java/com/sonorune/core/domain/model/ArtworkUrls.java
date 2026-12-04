package com.sonorune.core.domain.model;

import java.net.URI;

/**
 * The rule for which artwork URLs Sonorune will ever download from, shared by the models and by
 * adapters that choose between several artwork sources.
 */
public final class ArtworkUrls {

    private ArtworkUrls() {}

    /**
     * Returns whether {@code url} may be used for artwork: it must be absolute and use {@code
     * https}, so artwork is never fetched over plain HTTP or from local files.
     *
     * @param url the candidate URL
     * @return {@code true} if Sonorune may download artwork from it
     */
    public static boolean isAllowed(URI url) {
        return url.isAbsolute() && "https".equalsIgnoreCase(url.getScheme());
    }
}
