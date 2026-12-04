package com.sonorune.infrastructure.filesystem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Uses a temporary data folder. A second Sonorune is simulated inside this test process: the file
 * lock then reports the overlap, which counts as "already running" just like another process.
 */
class SingleInstanceTest {

    @TempDir Path dataDirectory;

    @Test
    void theFirstSonoruneGetsTheLock() {
        try (SingleInstance first = SingleInstance.tryAcquire(dataDirectory).orElseThrow()) {
            assertThat(first).isNotNull();
            assertThat(dataDirectory.resolve(SingleInstance.LOCK_FILE_NAME)).exists();
        }
    }

    @Test
    void aSecondSonoruneDoesNotGetTheLock() {
        try (SingleInstance first = SingleInstance.tryAcquire(dataDirectory).orElseThrow()) {
            Optional<SingleInstance> second = SingleInstance.tryAcquire(dataDirectory);

            assertThat(second).isEmpty();
            assertThat(first).isNotNull(); // still holds the lock
        }
    }

    @Test
    void theLockIsFreeAgainAfterClosing() {
        SingleInstance.tryAcquire(dataDirectory).orElseThrow().close();

        try (SingleInstance next = SingleInstance.tryAcquire(dataDirectory).orElseThrow()) {
            assertThat(next).isNotNull();
        }
    }

    @Test
    void createsTheDataFolderOnFirstStart() {
        Path fresh = dataDirectory.resolve("new").resolve("Sonorune");

        try (SingleInstance first = SingleInstance.tryAcquire(fresh).orElseThrow()) {
            assertThat(first).isNotNull();
            assertThat(fresh).isDirectory();
        }
    }

    @Test
    void aSecondLaunchMakesTheRunningOneShowItself() throws Exception {
        Semaphore shown = new Semaphore(0);
        try (SingleInstance first = SingleInstance.tryAcquire(dataDirectory).orElseThrow()) {
            first.onShowRequested(shown::release);

            SingleInstance.requestShow(dataDirectory);

            assertThat(shown.tryAcquire(10, TimeUnit.SECONDS)).isTrue();
            assertThat(dataDirectory.resolve(SingleInstance.REQUEST_FILE_NAME)).doesNotExist();
        }
    }

    @Test
    void handlesEveryLaunchNotJustTheFirst() throws Exception {
        Semaphore shown = new Semaphore(0);
        try (SingleInstance first = SingleInstance.tryAcquire(dataDirectory).orElseThrow()) {
            first.onShowRequested(shown::release);

            SingleInstance.requestShow(dataDirectory);
            assertThat(shown.tryAcquire(10, TimeUnit.SECONDS)).isTrue();
            SingleInstance.requestShow(dataDirectory);
            assertThat(shown.tryAcquire(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void handlesARequestThatArrivedBeforeWatchingStarted() throws Exception {
        Semaphore shown = new Semaphore(0);
        try (SingleInstance first = SingleInstance.tryAcquire(dataDirectory).orElseThrow()) {
            SingleInstance.requestShow(dataDirectory);

            first.onShowRequested(shown::release);

            assertThat(shown.tryAcquire(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void aFailingActionDoesNotStopTheWatching() throws Exception {
        Semaphore attempts = new Semaphore(0);
        try (SingleInstance first = SingleInstance.tryAcquire(dataDirectory).orElseThrow()) {
            first.onShowRequested(
                    () -> {
                        attempts.release();
                        throw new IllegalStateException("the window is gone");
                    });

            SingleInstance.requestShow(dataDirectory);
            assertThat(attempts.tryAcquire(10, TimeUnit.SECONDS)).isTrue();
            SingleInstance.requestShow(dataDirectory);
            assertThat(attempts.tryAcquire(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void stopsWatchingAfterClosing() throws Exception {
        Semaphore shown = new Semaphore(0);
        SingleInstance first = SingleInstance.tryAcquire(dataDirectory).orElseThrow();
        first.onShowRequested(shown::release);
        first.close();

        SingleInstance.requestShow(dataDirectory);

        assertThat(shown.tryAcquire(1, TimeUnit.SECONDS)).isFalse();
        assertThat(Files.exists(dataDirectory.resolve(SingleInstance.REQUEST_FILE_NAME))).isTrue();
    }

    @Test
    void watchesOnlyOnce() {
        try (SingleInstance first = SingleInstance.tryAcquire(dataDirectory).orElseThrow()) {
            first.onShowRequested(() -> {});

            assertThatThrownBy(() -> first.onShowRequested(() -> {}))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void reportsADataFolderThatCantBeCreated() throws Exception {
        Path blocker = Files.writeString(dataDirectory.resolve("blocker"), "a file");

        assertThatThrownBy(() -> SingleInstance.tryAcquire(blocker.resolve("Sonorune")))
                .isInstanceOf(java.io.UncheckedIOException.class);
    }

    @Test
    void reportsARequestThatCantBeWritten() {
        assertThatThrownBy(() -> SingleInstance.requestShow(dataDirectory.resolve("missing")))
                .isInstanceOf(java.io.UncheckedIOException.class);
    }

    @Test
    void rejectsMissingArguments() {
        assertThatThrownBy(() -> SingleInstance.tryAcquire(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> SingleInstance.requestShow(null))
                .isInstanceOf(NullPointerException.class);
    }
}
