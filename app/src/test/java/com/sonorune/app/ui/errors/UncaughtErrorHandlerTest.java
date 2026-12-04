package com.sonorune.app.ui.errors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.app.ui.common.QueuedExecutor;
import org.junit.jupiter.api.Test;

class UncaughtErrorHandlerTest {

    private final QueuedExecutor uiThread = new QueuedExecutor();
    private boolean onUiThread;
    private int bannersShown;

    private final UncaughtErrorHandler handler =
            new UncaughtErrorHandler(() -> onUiThread, uiThread, () -> bannersShown++);

    @Test
    void anErrorOnTheUiThreadShowsTheBannerAfterwards() {
        onUiThread = true;

        handler.uncaughtException(Thread.currentThread(), new IllegalStateException("broken"));

        assertThat(bannersShown).isZero(); // not inside the code that just failed
        uiThread.runAll();
        assertThat(bannersShown).isEqualTo(1);
    }

    @Test
    void anErrorOnABackgroundThreadIsOnlyLogged() {
        onUiThread = false;

        handler.uncaughtException(new Thread("sonorune-covers"), new IllegalStateException("x"));
        uiThread.runAll();

        assertThat(bannersShown).isZero();
        assertThat(uiThread.isEmpty()).isTrue();
    }

    @Test
    void neverThrowsEvenIfShowingTheErrorFails() {
        UncaughtErrorHandler failing =
                new UncaughtErrorHandler(
                        () -> true,
                        task -> {
                            throw new IllegalStateException("the UI thread is gone");
                        },
                        () -> {});

        assertThatCode(
                        () ->
                                failing.uncaughtException(
                                        Thread.currentThread(), new OutOfMemoryError("test")))
                .doesNotThrowAnyException();
    }

    @Test
    void handlesErrorsWithoutAMessage() {
        onUiThread = true;

        assertThatCode(() -> handler.uncaughtException(Thread.currentThread(), new Error()))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsMissingArguments() {
        assertThatThrownBy(() -> new UncaughtErrorHandler(null, uiThread, () -> {}))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new UncaughtErrorHandler(() -> true, null, () -> {}))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new UncaughtErrorHandler(() -> true, uiThread, null))
                .isInstanceOf(NullPointerException.class);
    }
}
