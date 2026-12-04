package com.sonorune.core.domain.model;

import java.util.Objects;

/**
 * What is playing right now, as last reported by the browser. Held in memory only; never saved
 * (CLAUDE.md: only scrobbles are persisted).
 *
 * @param song the song, as reported in the latest {@code nowplaying}, {@code paused}, or {@code
 *     resumedplaying} event
 * @param paused whether playback is paused
 */
public record NowPlaying(PlayReport song, boolean paused) {

    /**
     * Validates the state.
     *
     * @throws NullPointerException if {@code song} is null
     */
    public NowPlaying {
        Objects.requireNonNull(song, "song must not be null");
    }
}
