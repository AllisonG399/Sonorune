package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ArtworkUrlsTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://yt3.googleusercontent.com/abc=w544-h544-l90-rj",
                "HTTPS://lastfm-img.freetls.fastly.net/i/u/300x300/a.png"
            })
    void allowsAbsoluteHttpsUrls(String url) {
        assertThat(ArtworkUrls.isAllowed(URI.create(url))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://lastfm-img.freetls.fastly.net/i/u/300x300/a.png",
                "file:///C:/Users/someone/cover.png",
                "ftp://example.com/cover.png",
                "/relative/cover.png",
                "cover.png"
            })
    void rejectsEverythingElse(String url) {
        assertThat(ArtworkUrls.isAllowed(URI.create(url))).isFalse();
    }
}
