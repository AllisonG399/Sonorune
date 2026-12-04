package com.sonorune.infrastructure.artwork.provider;

import java.net.URI;
import java.util.List;
import java.util.Locale;

/** The production allowlist from ADR 0010; see {@link ArtworkUrlPolicy#adr0010()}. */
final class Adr0010ArtworkUrlPolicy implements ArtworkUrlPolicy {

    static final Adr0010ArtworkUrlPolicy INSTANCE = new Adr0010ArtworkUrlPolicy();

    // "*.example.com": a subdomain of these, never the bare domain or a look-alike such as
    // "evilexample.com". Last.fm is deliberately absent: Sonorune replaces Last.fm.
    private static final List<String> SUBDOMAINS_OF = List.of("googleusercontent.com", "ytimg.com");

    private Adr0010ArtworkUrlPolicy() {}

    @Override
    public boolean allows(URI url) {
        if (url == null
                || !"https".equalsIgnoreCase(url.getScheme())
                || url.getHost() == null
                || url.getRawUserInfo() != null
                || (url.getPort() != -1 && url.getPort() != 443)) {
            return false;
        }
        String host = url.getHost().toLowerCase(Locale.ROOT);
        return SUBDOMAINS_OF.stream().anyMatch(domain -> host.endsWith("." + domain));
    }
}
