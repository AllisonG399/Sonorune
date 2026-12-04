package com.sonorune.infrastructure.filesystem;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Makes sure only one Sonorune runs per user (M8), and lets a second launch bring the running one
 * to the front.
 *
 * <p><b>The lock.</b> The first Sonorune locks {@value #LOCK_FILE_NAME} in the data folder with an
 * operating-system file lock and holds it until it quits. The operating system releases the lock
 * when the process ends, even after a crash, so a stale lock can't block the next start.
 *
 * <p><b>The signal.</b> A second launch can't get the lock. It writes {@value #REQUEST_FILE_NAME}
 * into the data folder and exits. The running Sonorune watches the folder, deletes the request, and
 * shows its window. A file needs no network port and no authentication: only the same user can
 * write to their data folder.
 */
public final class SingleInstance implements AutoCloseable {

    /** The lock file's name inside the data folder. */
    public static final String LOCK_FILE_NAME = "sonorune.lock";

    /** The "show your window" request's file name inside the data folder. */
    public static final String REQUEST_FILE_NAME = "show-window.request";

    private static final Logger LOG = LoggerFactory.getLogger(SingleInstance.class);

    private final Path dataDirectory;
    private final FileChannel channel; // kept open: closing it would release the lock
    private final FileLock lock;
    private final Object watchLock = new Object();
    private WatchService watcher; // guarded by watchLock

    private SingleInstance(Path dataDirectory, FileChannel channel, FileLock lock) {
        this.dataDirectory = dataDirectory;
        this.channel = channel;
        this.lock = lock;
    }

    /**
     * Tries to become the one running Sonorune.
     *
     * @param dataDirectory Sonorune's data folder; created if needed
     * @return the held lock, or empty if another Sonorune already holds it
     * @throws UncheckedIOException if the lock file can't be opened
     * @throws NullPointerException if {@code dataDirectory} is null
     */
    public static Optional<SingleInstance> tryAcquire(Path dataDirectory) {
        Objects.requireNonNull(dataDirectory, "data directory must not be null");
        FileChannel channel = null;
        try {
            Files.createDirectories(dataDirectory);
            channel =
                    FileChannel.open(
                            dataDirectory.resolve(LOCK_FILE_NAME),
                            StandardOpenOption.CREATE,
                            StandardOpenOption.WRITE);
            FileLock lock;
            try {
                lock = channel.tryLock();
            } catch (OverlappingFileLockException e) {
                lock = null; // this process already holds it (only happens in tests)
            }
            if (lock == null) {
                channel.close();
                return Optional.empty();
            }
            return Optional.of(new SingleInstance(dataDirectory, channel, lock));
        } catch (IOException e) {
            closeQuietly(channel);
            throw new UncheckedIOException("could not open the lock file in " + dataDirectory, e);
        }
    }

    /**
     * Asks the running Sonorune to show its window. Called by a second launch, which then exits.
     *
     * @param dataDirectory Sonorune's data folder
     * @throws UncheckedIOException if the request can't be written
     * @throws NullPointerException if {@code dataDirectory} is null
     */
    public static void requestShow(Path dataDirectory) {
        Objects.requireNonNull(dataDirectory, "data directory must not be null");
        try {
            Files.writeString(
                    dataDirectory.resolve(REQUEST_FILE_NAME),
                    Instant.now().toString(),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("could not ask the running Sonorune to show itself", e);
        }
    }

    /**
     * Starts watching for "show your window" requests on a background thread. A request that is
     * already waiting is handled at once.
     *
     * @param action what to do for each request; runs on the watching thread, so it must hand UI
     *     work to the UI thread
     * @throws UncheckedIOException if the folder can't be watched
     * @throws IllegalStateException if already watching
     */
    public void onShowRequested(Runnable action) {
        Objects.requireNonNull(action, "action must not be null");
        WatchService service;
        synchronized (watchLock) {
            if (watcher != null) {
                throw new IllegalStateException("already watching for requests");
            }
            try {
                service = dataDirectory.getFileSystem().newWatchService();
                dataDirectory.register(
                        service,
                        StandardWatchEventKinds.ENTRY_CREATE,
                        StandardWatchEventKinds.ENTRY_MODIFY);
            } catch (IOException e) {
                throw new UncheckedIOException("could not watch " + dataDirectory, e);
            }
            watcher = service;
        }
        handleRequest(action); // one may have arrived before the watching started
        Thread thread = new Thread(() -> watch(service, action), "sonorune-instance-watch");
        thread.setDaemon(true);
        thread.start();
    }

    /** Stops watching and releases the lock, so a new Sonorune can start. */
    @Override
    public void close() {
        synchronized (watchLock) {
            if (watcher != null) {
                closeQuietly(watcher);
                watcher = null;
            }
        }
        try {
            lock.release();
        } catch (IOException e) {
            LOG.warn("Couldn't release the single-instance lock; it is released on exit", e);
        }
        closeQuietly(channel);
    }

    private void watch(WatchService service, Runnable action) {
        try {
            while (true) {
                WatchKey key = service.take();
                for (WatchEvent<?> event : key.pollEvents()) {
                    if (REQUEST_FILE_NAME.equals(String.valueOf(event.context()))) {
                        handleRequest(action);
                    }
                }
                if (!key.reset()) {
                    LOG.warn("Stopped watching for a second Sonorune: the data folder is gone");
                    return;
                }
            }
        } catch (ClosedWatchServiceException e) {
            // close() was called: Sonorune is quitting.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Runs {@code action} once per request: only the thread that deletes the file runs it. */
    private void handleRequest(Runnable action) {
        try {
            if (Files.deleteIfExists(dataDirectory.resolve(REQUEST_FILE_NAME))) {
                LOG.info("Another Sonorune was started; showing this one instead");
                action.run();
            }
        } catch (IOException e) {
            LOG.warn("Couldn't handle a request from a second Sonorune", e);
        } catch (RuntimeException e) {
            LOG.error("Showing the window for a second Sonorune failed", e);
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception e) {
            LOG.debug("Ignoring a failure to close {}", closeable, e);
        }
    }
}
