package com.sonorune.infrastructure.artwork.provider;

import java.net.URI;

/**
 * Decides which URLs Sonorune may download artwork from. It is checked before every request,
 * including each redirect.
 *
 * <p>It is an interface so tests can allow a local plain-HTTP test server, while production always
 * uses {@link #adr0010()}.
 */
@FunctionalInterface
public interface ArtworkUrlPolicy {

    /**
     * Returns whether artwork may be downloaded from {@code url}.
     *
     * @param url the URL to check
     * @return {@code true} if it may be requested
     */
    boolean allows(URI url);

    /**
     * The production policy from ADR 0010: HTTPS on the default port, to an allowlisted host.
     *
     * <ul>
     *   <li>{@code *.googleusercontent.com} and {@code *.ytimg.com} (YouTube, YouTube Music)
     * </ul>
     *
     * <p>Last.fm's hosts are deliberately not allowed: Sonorune replaces Last.fm and never contacts
     * it.
     *
     * <p>Hosts are compared exactly by suffix, so look-alikes such as {@code
     * googleusercontent.com.evil.example} or {@code evilgoogleusercontent.com} are refused. IP
     * addresses never match.
     *
     * @return the policy
     */
    static ArtworkUrlPolicy adr0010() {
        return Adr0010ArtworkUrlPolicy.INSTANCE;
    }
}
