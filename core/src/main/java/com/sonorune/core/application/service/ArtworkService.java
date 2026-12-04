package com.sonorune.core.application.service;

import com.sonorune.core.domain.model.ArtworkImage;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.ports.ArtworkCache;
import com.sonorune.core.ports.ArtworkProvider;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds album artwork: from the cache if it's there, otherwise by downloading and caching it (ADR
 * 0010). It combines the two ports, {@link ArtworkProvider} and {@link ArtworkCache}, without
 * knowing how either works.
 *
 * <p>It is also a {@link PlayListener}: when a new play is saved, its cover is downloaded in the
 * background on the service's own single thread. The webhook reply never waits for artwork, and the
 * cover is usually cached before the window or the GitHub card asks for it.
 *
 * <p>A URL whose download failed isn't tried again for {@value #RETRY_AFTER_MINUTES} minutes, so a
 * dead link isn't requested on every play.
 */
public final class ArtworkService implements PlayListener, AutoCloseable {

    static final int RETRY_AFTER_MINUTES = 60;

    private static final Logger LOG = LoggerFactory.getLogger(ArtworkService.class);
    private static final Duration RETRY_AFTER = Duration.ofMinutes(RETRY_AFTER_MINUTES);

    private final ArtworkProvider provider;
    private final ArtworkCache cache;
    private final Clock clock;
    private final ExecutorService background;
    private final Map<URI, Instant> failedAt = new ConcurrentHashMap<>();

    /** For tests: lets them run background work on a thread (or inline) of their choice. */
    ArtworkService(
            ArtworkProvider provider, ArtworkCache cache, Clock clock, ExecutorService background) {
        this.provider = Objects.requireNonNull(provider, "provider must not be null");
        this.cache = Objects.requireNonNull(cache, "cache must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.background = Objects.requireNonNull(background, "background must not be null");
    }

    /**
     * Creates the service with one background thread for downloads. Call {@link #close()} when the
     * app stops.
     *
     * @param provider downloads artwork
     * @param cache stores artwork
     * @param clock tells the time, for the retry pause
     * @return the service
     */
    public static ArtworkService create(ArtworkProvider provider, ArtworkCache cache, Clock clock) {
        ExecutorService background =
                Executors.newSingleThreadExecutor(
                        task -> {
                            Thread thread = new Thread(task, "artwork-download");
                            thread.setDaemon(true); // never keeps the app alive
                            return thread;
                        });
        return new ArtworkService(provider, cache, clock, background);
    }

    /**
     * Returns the cached cover for {@code url}, downloading and caching it first if needed. Blocks
     * while downloading (up to the provider's timeout): never call it on the JavaFX Application
     * Thread.
     *
     * @param url the artwork URL stored on the track
     * @return the cover file, or empty if it isn't available (yet), so show the placeholder
     */
    public Optional<Path> artworkFor(URI url) {
        Objects.requireNonNull(url, "url must not be null");
        Optional<Path> cached = findCached(url);
        if (cached.isPresent()) {
            return cached;
        }
        Instant failed = failedAt.get(url);
        if (failed != null && clock.instant().isBefore(failed.plus(RETRY_AFTER))) {
            return Optional.empty(); // failed recently: don't ask again yet
        }
        Optional<ArtworkImage> image = provider.download(url);
        if (image.isEmpty()) {
            failedAt.put(url, clock.instant()); // the provider has logged why
            return Optional.empty();
        }
        failedAt.remove(url);
        try {
            return Optional.of(cache.store(url, image.get()));
        } catch (UncheckedIOException e) {
            LOG.warn("Downloaded artwork but couldn't cache it: {}", url, e);
            return Optional.empty();
        }
    }

    /**
     * Returns the cover for {@code url} only if it is already cached. Never downloads, so it is
     * quick, but it still reads the disk.
     *
     * @param url the artwork URL stored on the track
     * @return the cover file, or empty if it isn't cached
     */
    public Optional<Path> cachedArtworkFor(URI url) {
        return findCached(Objects.requireNonNull(url, "url must not be null"));
    }

    /**
     * Queues a background download of the new play's cover, if it has one. Returns immediately: it
     * runs on the webhook thread before the reply (ADR 0008).
     */
    @Override
    public void playSaved(PlayReport play) {
        play.artworkUrl().ifPresent(this::prefetch);
    }

    /**
     * Queues a background download of {@code url}'s cover. Does nothing after {@link #close()}.
     *
     * @param url the artwork URL
     */
    public void prefetch(URI url) {
        Objects.requireNonNull(url, "url must not be null");
        try {
            background.execute(
                    () -> {
                        try {
                            artworkFor(url);
                        } catch (RuntimeException e) {
                            LOG.error("Unexpected error while fetching artwork {}", url, e);
                        }
                    });
        } catch (RejectedExecutionException e) {
            LOG.debug("Not fetching artwork after shutdown: {}", url);
        }
    }

    /** Stops the background thread; downloads in progress are abandoned. */
    @Override
    public void close() {
        background.shutdownNow();
        try {
            if (!background.awaitTermination(2, TimeUnit.SECONDS)) {
                LOG.warn("Artwork downloads didn't stop within 2 seconds");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Optional<Path> findCached(URI url) {
        try {
            return cache.find(url);
        } catch (UncheckedIOException e) {
            LOG.warn("Couldn't read the artwork cache for {}", url, e);
            return Optional.empty();
        }
    }
}
