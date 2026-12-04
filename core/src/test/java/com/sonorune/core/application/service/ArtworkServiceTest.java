package com.sonorune.core.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sonorune.core.domain.model.ArtworkImage;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.ports.ArtworkCache;
import com.sonorune.core.ports.ArtworkProvider;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Unit tests with fake ports: no network, no files. */
class ArtworkServiceTest {

    private static final URI COVER = URI.create("https://yt3.googleusercontent.com/cover=w544");
    private static final ArtworkImage JPEG =
            ArtworkImage.fromBytes(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1})
                    .orElseThrow();

    private final FakeProvider provider = new FakeProvider();
    private final FakeCache cache = new FakeCache();
    private final MutableClock clock = new MutableClock(Instant.ofEpochSecond(1_796_320_000L));
    private final ArtworkService service =
            new ArtworkService(provider, cache, clock, new DirectExecutorService());

    // --- artworkFor ---

    @Test
    void usesTheCacheWithoutDownloading() {
        Path cached = cache.store(COVER, JPEG);

        assertThat(service.artworkFor(COVER)).contains(cached);
        assertThat(provider.downloads).hasValue(0);
    }

    @Test
    void downloadsCachesAndReturnsAMissingCover() {
        provider.answer = Optional.of(JPEG);

        Optional<Path> file = service.artworkFor(COVER);

        assertThat(file).isPresent();
        assertThat(cache.find(COVER)).isEqualTo(file);
        assertThat(provider.downloads).hasValue(1);
    }

    @Test
    void downloadsEachCoverOnlyOnce() {
        provider.answer = Optional.of(JPEG);

        service.artworkFor(COVER);
        service.artworkFor(COVER);
        service.artworkFor(COVER);

        assertThat(provider.downloads).hasValue(1);
    }

    @Test
    void cachedArtworkForNeverDownloads() {
        provider.answer = Optional.of(JPEG);

        assertThat(service.cachedArtworkFor(COVER)).isEmpty();
        assertThat(provider.downloads).hasValue(0);
    }

    // --- the retry pause ---

    @Test
    void doesNotRetryAFailedCoverWithinAnHour() {
        service.artworkFor(COVER); // fails: provider returns empty

        clock.advance(Duration.ofMinutes(59));
        provider.answer = Optional.of(JPEG); // it would work now, but we don't ask yet

        assertThat(service.artworkFor(COVER)).isEmpty();
        assertThat(provider.downloads).hasValue(1);
    }

    @Test
    void retriesAFailedCoverAfterAnHour() {
        service.artworkFor(COVER);

        clock.advance(Duration.ofMinutes(ArtworkService.RETRY_AFTER_MINUTES));
        provider.answer = Optional.of(JPEG);

        assertThat(service.artworkFor(COVER)).isPresent();
        assertThat(provider.downloads).hasValue(2);
    }

    // --- failures never escape ---

    @Test
    void survivesACacheThatCannotWrite() {
        provider.answer = Optional.of(JPEG);
        cache.failWrites = true;

        assertThat(service.artworkFor(COVER)).isEmpty();
    }

    @Test
    void survivesACacheThatCannotRead() {
        cache.failReads = true;

        assertThat(service.artworkFor(COVER)).isEmpty();
        assertThat(service.cachedArtworkFor(COVER)).isEmpty();
    }

    // --- as a PlayListener ---

    @Test
    void prefetchesTheCoverOfANewPlay() {
        provider.answer = Optional.of(JPEG);

        service.playSaved(play(Optional.of(COVER)));

        assertThat(cache.find(COVER)).isPresent();
    }

    @Test
    void doesNothingForAPlayWithoutArtwork() {
        service.playSaved(play(Optional.empty()));

        assertThat(provider.downloads).hasValue(0);
    }

    @Test
    void aFailingPrefetchNeverThrowsIntoTheWebhook() {
        provider.throwOnDownload = true;

        service.playSaved(play(Optional.of(COVER))); // must not throw
    }

    @Test
    void ignoresPrefetchesAfterClose() {
        service.close();

        service.playSaved(play(Optional.of(COVER))); // must not throw

        assertThat(provider.downloads).hasValue(0);
    }

    // --- with a real background thread ---

    @Test
    void createRunsPrefetchesOnABackgroundThread() throws InterruptedException {
        provider.answer = Optional.of(JPEG);
        try (ArtworkService real = ArtworkService.create(provider, cache, clock)) {
            real.prefetch(COVER);

            for (int i = 0; i < 100 && cache.find(COVER).isEmpty(); i++) {
                Thread.sleep(20);
            }
            assertThat(cache.find(COVER)).isPresent();
            assertThat(provider.lastThread).isEqualTo("artwork-download");
        }
    }

    // --- fakes ---

    private static PlayReport play(Optional<URI> artwork) {
        return new PlayReport(
                "Tempo",
                "Lizzo",
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                artwork,
                Instant.ofEpochSecond(1_796_318_100L),
                Optional.empty());
    }

    private static final class FakeProvider implements ArtworkProvider {
        final AtomicInteger downloads = new AtomicInteger();
        volatile Optional<ArtworkImage> answer = Optional.empty();
        volatile boolean throwOnDownload;
        volatile String lastThread;

        @Override
        public Optional<ArtworkImage> download(URI url) {
            downloads.incrementAndGet();
            lastThread = Thread.currentThread().getName();
            if (throwOnDownload) {
                throw new IllegalStateException("broken provider");
            }
            return answer;
        }
    }

    private static final class FakeCache implements ArtworkCache {
        final Map<URI, Path> files = new ConcurrentHashMap<>();
        volatile boolean failWrites;
        volatile boolean failReads;

        @Override
        public Optional<Path> find(URI url) {
            if (failReads) {
                throw new UncheckedIOException(new IOException("disk unreadable"));
            }
            return Optional.ofNullable(files.get(url));
        }

        @Override
        public Path store(URI url, ArtworkImage image) {
            if (failWrites) {
                throw new UncheckedIOException(new IOException("disk full"));
            }
            Path file = Path.of("artwork", Integer.toHexString(url.hashCode()) + ".jpg");
            files.put(url, file);
            return file;
        }
    }
}
