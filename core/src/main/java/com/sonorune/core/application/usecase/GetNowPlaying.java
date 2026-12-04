package com.sonorune.core.application.usecase;

import com.sonorune.core.application.service.PlaybackTracker;
import com.sonorune.core.domain.model.NowPlaying;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads what is playing right now.
 *
 * <p>Gives the UI read-only access to the {@link PlaybackTracker}. The tracker's update methods
 * belong to the webhook, so the presentation layer gets this use case instead of the tracker.
 */
public final class GetNowPlaying {

    private final PlaybackTracker tracker;

    /**
     * Creates the use case.
     *
     * @param tracker the in-memory playback state
     * @throws NullPointerException if {@code tracker} is null
     */
    public GetNowPlaying(PlaybackTracker tracker) {
        this.tracker = Objects.requireNonNull(tracker, "tracker must not be null");
    }

    /**
     * Returns what is playing now.
     *
     * <p>Reads memory only and returns at once, so it is safe to call on the JavaFX Application
     * Thread, for example from a timer.
     *
     * @return the current song and whether it is paused; empty if nothing was reported or the last
     *     report has expired
     */
    public Optional<NowPlaying> execute() {
        return tracker.current();
    }
}
