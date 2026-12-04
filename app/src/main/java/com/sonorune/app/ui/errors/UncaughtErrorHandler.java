package com.sonorune.app.ui.errors;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The last line of defence: logs every error that no code caught, on any thread, so nothing fails
 * invisibly.
 *
 * <p>Installed for all threads by {@code Launcher}. An error on the JavaFX Application Thread (for
 * example in a click handler) doesn't stop that thread, but the window may now show something
 * half-updated, so the user is also told, through {@code onUiError}. Errors on background threads
 * are only logged: the code there already handles the failures it expects.
 *
 * <p>The handler never throws: if even logging fails, it falls back to standard error.
 */
public final class UncaughtErrorHandler implements Thread.UncaughtExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(UncaughtErrorHandler.class);

    private final BooleanSupplier onUiThread;
    private final Executor uiThread;
    private final Runnable onUiError;

    /**
     * Creates the handler.
     *
     * @param onUiThread tells whether the current thread is the JavaFX Application Thread; in the
     *     app, {@code Platform::isFxApplicationThread}
     * @param uiThread runs {@code onUiError} on the UI thread; in the app, {@code
     *     Platform::runLater}
     * @param onUiError tells the user, for example by showing the error banner
     * @throws NullPointerException if an argument is null
     */
    public UncaughtErrorHandler(BooleanSupplier onUiThread, Executor uiThread, Runnable onUiError) {
        this.onUiThread = Objects.requireNonNull(onUiThread, "ui thread check must not be null");
        this.uiThread = Objects.requireNonNull(uiThread, "ui thread must not be null");
        this.onUiError = Objects.requireNonNull(onUiError, "ui error action must not be null");
    }

    @Override
    public void uncaughtException(Thread thread, Throwable error) {
        try {
            LOG.error("Unexpected error on thread {}", thread.getName(), error);
            if (onUiThread.getAsBoolean()) {
                // Later, not now: the window's code that just failed may be in the middle of an
                // update, and showing the banner shouldn't run inside it.
                uiThread.execute(onUiError);
            }
        } catch (Throwable failure) { // the safety net itself must never fail
            System.err.println("Sonorune: unexpected error on thread " + thread.getName());
            error.printStackTrace();
            System.err.println("Sonorune: and then, while handling it:");
            failure.printStackTrace();
        }
    }
}
