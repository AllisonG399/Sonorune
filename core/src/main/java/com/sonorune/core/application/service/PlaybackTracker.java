package com.sonorune.core.application.service;

import com.sonorune.core.domain.model.NowPlaying;
import com.sonorune.core.domain.model.PlayReport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Remembers what is playing right now, from {@code nowplaying}, {@code paused}, and {@code
 * resumedplaying} events. Memory only: nothing here is ever saved.
 *
 * <p><b>Latest event wins.</b> Each update carries the time the browser sent it. An update older
 * than the last one applied is ignored, because webhooks can arrive out of order. This also
 * resolves the track-change glitch from the spike: the first {@code nowplaying} after a skip mixes
 * two songs' metadata, but the corrected one always has a later send time.
 *
 * <p><b>Expiry</b> (ADR 0007). Web Scrobbler sends nothing when a tab or browser is closed, so the
 * state expires once the song's duration (or {@value #UNKNOWN_DURATION_MINUTES} minutes, if
 * unknown) has passed since the last update.
 *
 * <p>Thread-safe: updated by webhook threads, read by the UI and the GitHub card.
 */
public final class PlaybackTracker {

    static final int UNKNOWN_DURATION_MINUTES = 10;
    private static final Duration UNKNOWN_DURATION = Duration.ofMinutes(UNKNOWN_DURATION_MINUTES);

    private final Clock clock;
    private final Object lock = new Object();
    private NowPlaying state; // guarded by lock; null when nothing is known
    private Instant lastSentAt; // guarded by lock
    private Instant lastUpdatedAt; // guarded by lock

    /**
     * Creates a tracker with nothing playing.
     *
     * @param clock tells the current time, for expiry
     * @throws NullPointerException if {@code clock} is null
     */
    public PlaybackTracker(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Records that {@code song} started playing.
     *
     * @param song the song
     * @param sentAt when the browser sent the event; null to use the current time
     */
    public void nowPlaying(PlayReport song, Instant sentAt) {
        apply(new NowPlaying(song, false), sentAt);
    }

    /**
     * Records that playback of {@code song} paused.
     *
     * @param song the song
     * @param sentAt when the browser sent the event; null to use the current time
     */
    public void paused(PlayReport song, Instant sentAt) {
        apply(new NowPlaying(song, true), sentAt);
    }

    /**
     * Records that playback of {@code song} resumed.
     *
     * @param song the song
     * @param sentAt when the browser sent the event; null to use the current time
     */
    public void resumed(PlayReport song, Instant sentAt) {
        apply(new NowPlaying(song, false), sentAt);
    }

    /**
     * Returns what is playing now.
     *
     * @return the current state, or empty if nothing was reported or the last report has expired
     */
    public Optional<NowPlaying> current() {
        synchronized (lock) {
            if (state == null) {
                return Optional.empty();
            }
            Duration lifetime = state.song().duration().orElse(UNKNOWN_DURATION);
            Instant expiresAt = lastUpdatedAt.plus(lifetime);
            if (!clock.instant().isBefore(expiresAt)) {
                return Optional.empty();
            }
            return Optional.of(state);
        }
    }

    private void apply(NowPlaying update, Instant sentAt) {
        Instant now = clock.instant();
        Instant sent = sentAt == null ? now : sentAt;
        synchronized (lock) {
            if (lastSentAt != null && sent.isBefore(lastSentAt)) {
                return; // an older event arriving late: ignore it
            }
            state = update;
            lastSentAt = sent;
            lastUpdatedAt = now;
        }
    }
}
