package com.sonorune.infrastructure.artwork.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ArtworkUrlPolicyTest {

    private final ArtworkUrlPolicy policy = ArtworkUrlPolicy.adr0010();

    @ParameterizedTest
    @ValueSource(
            strings = {
                // The real host from the Web Scrobbler spike.
                "https://yt3.googleusercontent.com/Y1g2sIdzam7a=w544-h544-l90-rj",
                // Other YouTube image hosts.
                "https://lh3.googleusercontent.com/a.jpg",
                "https://i.ytimg.com/vi/abc/hqdefault.jpg",
                "https://YT3.GoogleUserContent.com/a.jpg", // host case doesn't matter
                "https://yt3.googleusercontent.com:443/a.jpg" // explicit default port
            })
    void allowsTheAllowlistedHostsOverHttps(String url) {
        assertThat(policy.allows(URI.create(url))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://yt3.googleusercontent.com/a.jpg", // not HTTPS
                "https://yt3.googleusercontent.com:8443/a.jpg", // unusual port
                "https://user@yt3.googleusercontent.com/a.jpg", // credentials in the URL
                "https://googleusercontent.com/a.jpg", // the bare domain, not a subdomain
                "https://evilgoogleusercontent.com/a.jpg", // look-alike without the dot
                "https://yt3.googleusercontent.com.evil.example/a.jpg", // suffix trick
                // Last.fm: never contacted, because Sonorune replaces Last.fm.
                "https://lastfm-img.freetls.fastly.net/i/u/300x300/b342c547.png", // real spike host
                "https://lastfm-img2.fastly.net/i/u/a.png",
                "https://last.fm/a.png",
                "https://www.last.fm/a.png",
                "https://evil.example/a.jpg",
                "https://127.0.0.1/a.jpg", // IP addresses never match
                "https://192.168.1.1/router.png",
                "file:///C:/Users/someone/a.jpg",
                "/relative/a.jpg"
            })
    void refusesEverythingElse(String url) {
        assertThat(policy.allows(URI.create(url))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"https:///a.jpg", "https:a.jpg"})
    void refusesUrlsWithoutAHost(String url) {
        assertThat(policy.allows(URI.create(url))).isFalse();
    }
}
