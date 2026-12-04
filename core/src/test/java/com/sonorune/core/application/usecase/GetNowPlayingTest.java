package com.sonorune.core.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.application.service.PlaybackTracker;
import com.sonorune.core.domain.model.NowPlaying;
import com.sonorune.core.domain.model.PlayReport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GetNowPlayingTest {

    private static final Instant START = Instant.ofEpochSecond(1_796_317_758L);

    private final PlaybackTracker tracker = new PlaybackTracker(Clock.fixed(START, ZoneOffset.UTC));
    private final GetNowPlaying getNowPlaying = new GetNowPlaying(tracker);

    @Test
    void reportsNothingWhenNothingIsPlaying() {
        assertThat(getNowPlaying.execute()).isEmpty();
    }

    @Test
    void reportsTheSongThatIsPlaying() {
        tracker.nowPlaying(song("Run Away to Mars"), START);

        NowPlaying now = getNowPlaying.execute().orElseThrow();
        assertThat(now.song().trackTitle()).isEqualTo("Run Away to Mars");
        assertThat(now.paused()).isFalse();
    }

    @Test
    void reportsWhenPlaybackIsPaused() {
        PlayReport song = song("Run Away to Mars");
        tracker.nowPlaying(song, START);
        tracker.paused(song, START.plusSeconds(1));

        assertThat(getNowPlaying.execute().orElseThrow().paused()).isTrue();
    }

    @Test
    void rejectsAMissingTracker() {
        assertThatThrownBy(() -> new GetNowPlaying(null)).isInstanceOf(NullPointerException.class);
    }

    private static PlayReport song(String title) {
        return new PlayReport(
                title,
                "Talk",
                Optional.of("Run Away to Mars"),
                Optional.empty(),
                Optional.of(Duration.ofSeconds(204)),
                Optional.empty(),
                START,
                Optional.of("youtube-music"));
    }
}
