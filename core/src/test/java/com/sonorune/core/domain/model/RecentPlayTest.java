package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RecentPlayTest {

    private static final Instant PLAYED_AT = Instant.ofEpochSecond(1_796_318_429L);

    @Test
    void keepsAllValues() {
        URI artwork = URI.create("https://yt3.googleusercontent.com/example=w544-h544-l90-rj");
        RecentPlay play =
                new RecentPlay(
                        PLAYED_AT,
                        "The Fool",
                        "Qveen Herby & THOT SQUAD",
                        Optional.of("Isle Of Qveen"),
                        Optional.of(artwork));

        assertThat(play.playedAt()).isEqualTo(PLAYED_AT);
        assertThat(play.trackTitle()).isEqualTo("The Fool");
        assertThat(play.artistName()).isEqualTo("Qveen Herby & THOT SQUAD");
        assertThat(play.albumTitle()).contains("Isle Of Qveen");
        assertThat(play.artworkUrl()).contains(artwork);
    }

    @Test
    void albumAndArtworkMayBeAbsent() {
        RecentPlay play =
                new RecentPlay(PLAYED_AT, "Tempo", "Lizzo", Optional.empty(), Optional.empty());

        assertThat(play.albumTitle()).isEmpty();
        assertThat(play.artworkUrl()).isEmpty();
    }

    @Test
    void rejectsNulls() {
        assertThatThrownBy(
                        () ->
                                new RecentPlay(
                                        null, "Tempo", "Lizzo", Optional.empty(), Optional.empty()))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("played at");
        assertThatThrownBy(
                        () -> new RecentPlay(PLAYED_AT, "Tempo", "Lizzo", null, Optional.empty()))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("Optional.empty()");
    }

    @Test
    void rejectsBlankTitleOrArtist() {
        assertThatThrownBy(
                        () ->
                                new RecentPlay(
                                        PLAYED_AT,
                                        " ",
                                        "Lizzo",
                                        Optional.empty(),
                                        Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
                        () ->
                                new RecentPlay(
                                        PLAYED_AT, "Tempo", "", Optional.empty(), Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
