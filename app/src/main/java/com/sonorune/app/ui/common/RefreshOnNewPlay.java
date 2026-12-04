package com.sonorune.app.ui.common;

import com.sonorune.core.application.service.PlayListener;
import com.sonorune.core.domain.model.PlayReport;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Refreshes part of the window when a new play has been saved: the Observer side of live updates.
 *
 * <p>{@link #playSaved} runs on the webhook thread before Web Scrobbler gets its reply (ADR 0008),
 * so it only hands {@code refresh} to the UI thread and returns. Plays that arrive before the
 * refresh has run, for example several cached scrobbles in one request, share one refresh: it reads
 * the newest list anyway.
 */
public final class RefreshOnNewPlay implements PlayListener {

    private final Executor uiThread;
    private final Runnable refresh;
    private final AtomicBoolean pending = new AtomicBoolean();

    /**
     * Creates the listener.
     *
     * @param uiThread runs the refresh; in the app, {@code Platform::runLater}
     * @param refresh what to do on the UI thread, for example reloading the recent plays
     * @throws NullPointerException if an argument is null
     */
    public RefreshOnNewPlay(Executor uiThread, Runnable refresh) {
        this.uiThread = Objects.requireNonNull(uiThread, "ui thread must not be null");
        this.refresh = Objects.requireNonNull(refresh, "refresh must not be null");
    }

    @Override
    public void playSaved(PlayReport play) {
        if (pending.compareAndSet(false, true)) {
            uiThread.execute(
                    () -> {
                        pending.set(false); // before refreshing: a play saved now gets its own
                        refresh.run();
                    });
        }
    }
}
