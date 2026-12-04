package com.sonorune.app.ui.common;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs slow work (database reads, artwork loading) off the JavaFX Application Thread and hands the
 * result back on it.
 *
 * <p>View models use this instead of creating threads or calling {@code Platform.runLater}
 * themselves, so they stay small and can be tested without a running JavaFX toolkit: tests pass
 * executors that run everything at once.
 *
 * <p><b>Order.</b> With a single-thread worker, jobs finish in the order they were submitted, and
 * their results are handed back in that order too. A newer reload is therefore never overwritten by
 * an older one that finished late.
 *
 * <p><b>Failures</b> are logged here, with the job's description, and then handed to the failure
 * callback, so the view model only has to decide what to show.
 */
public final class BackgroundRunner {

    private static final Logger LOG = LoggerFactory.getLogger(BackgroundRunner.class);

    private final Executor worker;
    private final Executor uiThread;

    /**
     * Creates a runner.
     *
     * @param worker runs the slow work; a single-thread executor keeps results in order
     * @param uiThread runs the callbacks; in the app, the JavaFX Application Thread
     * @throws NullPointerException if an argument is null
     */
    public BackgroundRunner(Executor worker, Executor uiThread) {
        this.worker = Objects.requireNonNull(worker, "worker must not be null");
        this.uiThread = Objects.requireNonNull(uiThread, "ui thread must not be null");
    }

    /**
     * Creates a runner that hands results to the JavaFX Application Thread.
     *
     * @param worker runs the slow work; a single-thread executor keeps results in order
     * @return the runner
     * @throws NullPointerException if {@code worker} is null
     */
    public static BackgroundRunner deliveringToFxThread(Executor worker) {
        return new BackgroundRunner(worker, Platform::runLater);
    }

    /**
     * Runs {@code work} on the worker, then exactly one of the callbacks on the UI thread.
     *
     * @param description what the work does, for the log, for example "Loading recent plays"
     * @param work the slow work; may throw
     * @param onSuccess receives the result of {@code work}
     * @param onFailure receives the exception {@code work} threw, already logged
     * @param <T> the type of the result
     * @throws NullPointerException if an argument is null
     * @throws java.util.concurrent.RejectedExecutionException if the worker no longer accepts work,
     *     for example after the app has shut it down
     */
    public <T> void run(
            String description,
            Callable<? extends T> work,
            Consumer<? super T> onSuccess,
            Consumer<? super Exception> onFailure) {
        Objects.requireNonNull(description, "description must not be null");
        Objects.requireNonNull(work, "work must not be null");
        Objects.requireNonNull(onSuccess, "success callback must not be null");
        Objects.requireNonNull(onFailure, "failure callback must not be null");
        worker.execute(
                () -> {
                    T result;
                    try {
                        result = work.call();
                    } catch (Exception e) {
                        LOG.warn("{} failed", description, e);
                        uiThread.execute(() -> onFailure.accept(e));
                        return;
                    }
                    uiThread.execute(() -> onSuccess.accept(result));
                });
    }
}
