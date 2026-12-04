package com.sonorune.core.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.NowPlaying;
import com.sonorune.core.domain.model.PlayReport;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PlaybackTrackerTest {

    private static final Instant START = Instant.ofEpochSecond(1_796_317_758L);

    private final MutableClock clock = new MutableClock(START);
    private final PlaybackTracker tracker = new PlaybackTracker(clock);

    @Test
    void knowsNothingAtFirst() {
        assertThat(tracker.current()).isEmpty();
    }

    @Test
    void remembersWhatIsPlaying() {
        tracker.nowPlaying(song("Bad at Love", Duration.ofSeconds(181)), START);

        NowPlaying now = tracker.current().orElseThrow();
        assertThat(now.song().trackTitle()).isEqualTo("Bad at Love");
        assertThat(now.paused()).isFalse();
    }

    @Test
    void tracksPauseAndResume() {
        PlayReport song = song("Bad at Love", Duration.ofSeconds(181));
        tracker.nowPlaying(song, START);

        tracker.paused(song, START.plusSeconds(30));
        assertThat(tracker.current().orElseThrow().paused()).isTrue();

        tracker.resumed(song, START.plusSeconds(31));
        assertThat(tracker.current().orElseThrow().paused()).isFalse();
    }

    // --- latest event wins ---

    @Test
    void theCorrectedNowPlayingAfterATrackChangeWins() {
        // Real spike data: on a skip, the first nowplaying carries the previous song's metadata,
        // and the corrected one is sent about a second later.
        tracker.nowPlaying(song("Love Me Insane", null), Instant.ofEpochMilli(1_796_317_758_865L));
        tracker.nowPlaying(song("Bad At Love", null), Instant.ofEpochMilli(1_796_317_759_911L));

        assertThat(tracker.current().orElseThrow().song().trackTitle()).isEqualTo("Bad At Love");
    }

    @Test
    void ignoresAnOlderEventThatArrivesLate() {
        tracker.nowPlaying(song("Bad At Love", null), START.plusSeconds(10));

        tracker.nowPlaying(song("Love Me Insane", null), START); // sent earlier, arrived later

        assertThat(tracker.current().orElseThrow().song().trackTitle()).isEqualTo("Bad At Love");
    }

    @Test
    void usesTheCurrentTimeWhenAnEventHasNoSendTime() {
        tracker.nowPlaying(song("Tempo", null), null);

        assertThat(tracker.current()).isPresent();
    }

    // --- expiry (ADR 0007) ---

    @Test
    void expiresWhenTheSongsDurationHasPassedWithoutNews() {
        tracker.nowPlaying(song("Tempo", Duration.ofSeconds(175)), START);

        clock.advance(Duration.ofSeconds(174));
        assertThat(tracker.current()).isPresent();

        clock.advance(Duration.ofSeconds(1));
        assertThat(tracker.current()).isEmpty(); // tab probably closed
    }

    @Test
    void expiresAfterTenMinutesWhenTheDurationIsUnknown() {
        tracker.nowPlaying(song("The Fool", null), START);

        clock.advance(Duration.ofMinutes(9).plusSeconds(59));
        assertThat(tracker.current()).isPresent();

        clock.advance(Duration.ofSeconds(1));
        assertThat(tracker.current()).isEmpty();
    }

    @Test
    void eachNewEventRestartsTheExpiry() {
        PlayReport song = song("Tempo", Duration.ofSeconds(175));
        tracker.nowPlaying(song, START);

        clock.advance(Duration.ofSeconds(170));
        tracker.paused(song, START.plusSeconds(170));
        clock.advance(Duration.ofSeconds(170));

        assertThat(tracker.current()).isPresent(); // 170 s after the pause, not 340 s after start
    }

    @Test
    void rejectsANullClock() {
        assertThatThrownBy(() -> new PlaybackTracker(null))
                .isInstanceOf(NullPointerException.class);
    }

    private static PlayReport song(String title, Duration duration) {
        return new PlayReport(
                title,
                "Halsey",
                Optional.empty(),
                Optional.empty(),
                Optional.ofNullable(duration),
                Optional.empty(),
                START,
                Optional.of("youtube-music"));
    }
}
