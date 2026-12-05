package com.sonorune.infrastructure.artwork.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.ArtworkImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Integration test on real files in a temporary folder, never the user's artwork. */
class FileArtworkCacheTest {

    private static final URI COVER =
            URI.create("https://yt3.googleusercontent.com/Y1g2sIdzam7a=w544-h544-l90-rj");
    private static final URI OTHER_COVER =
            URI.create("https://yt3.googleusercontent.com/VwN537MvmRJr=w544-h544-l90-rj");
    private static final ArtworkImage JPEG =
            image(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3});
    private static final ArtworkImage PNG =
            image(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 4, 5});

    @TempDir Path tempDir;

    private Path directory;
    private FileArtworkCache cache;

    @BeforeEach
    void setUp() {
        directory = tempDir.resolve("artwork");
        cache = new FileArtworkCache(directory);
    }

    @Test
    void findsNothingBeforeAnythingIsStored() {
        assertThat(cache.find(COVER)).isEmpty();
    }

    @Test
    void storesAndFindsACover() throws IOException {
        Path stored = cache.store(COVER, JPEG);

        assertThat(cache.find(COVER)).contains(stored);
        assertThat(Files.readAllBytes(stored)).isEqualTo(JPEG.bytes());
    }

    @Test
    void createsTheFolderOnFirstStore() {
        assertThat(directory).doesNotExist();

        cache.store(COVER, JPEG);

        assertThat(directory).isDirectory();
    }

    @Test
    void namesTheFileBySha256OfTheUrlWithTheRightExtension() {
        Path jpeg = cache.store(COVER, JPEG);
        Path png = cache.store(OTHER_COVER, PNG);

        assertThat(jpeg.getFileName().toString()).matches("[0-9a-f]{64}\\.jpg");
        assertThat(png.getFileName().toString()).matches("[0-9a-f]{64}\\.png");
        assertThat(jpeg.getParent()).isEqualTo(directory.toAbsolutePath());
    }

    @Test
    void usesTheKnownSha256Value() {
        // SHA-256 of "abc" is a published test vector, so the hashing is checked independently.
        assertThat(FileArtworkCache.fileNameFor(URI.create("abc")))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void differentUrlsGetDifferentFiles() {
        assertThat(cache.store(COVER, JPEG)).isNotEqualTo(cache.store(OTHER_COVER, JPEG));
    }

    @Test
    void theSameUrlAlwaysMapsToTheSameFileEvenAfterARestart() {
        Path stored = cache.store(COVER, JPEG);

        assertThat(new FileArtworkCache(directory).find(COVER)).contains(stored);
    }

    @Test
    void storingAgainReplacesTheFile() throws IOException {
        cache.store(COVER, JPEG);
        ArtworkImage newer = image(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 9, 9});

        Path stored = cache.store(COVER, newer);

        assertThat(Files.readAllBytes(stored)).isEqualTo(newer.bytes());
        assertThat(filesIn(directory)).hasSize(1);
    }

    @Test
    void doesNotRewriteACoverThatIsAlreadyStored() throws IOException {
        Path stored = cache.store(COVER, JPEG);
        FileTime before = FileTime.fromMillis(0);
        Files.setLastModifiedTime(stored, before); // mark the file, so a rewrite would show

        cache.store(COVER, JPEG);

        assertThat(Files.getLastModifiedTime(stored)).isEqualTo(before);
    }

    @Test
    void aUrlThatSwitchesFormatKeepsOnlyTheNewFile() {
        cache.store(COVER, JPEG);

        Path png = cache.store(COVER, PNG);

        assertThat(cache.find(COVER)).contains(png);
        assertThat(filesIn(directory)).containsExactly(png);
    }

    @Test
    void leavesNoTemporaryFilesBehind() {
        cache.store(COVER, JPEG);
        cache.store(OTHER_COVER, PNG);

        assertThat(filesIn(directory)).noneMatch(file -> file.toString().endsWith(".tmp"));
    }

    @Test
    void handlesManyThreadsStoringTheSameCoverAtOnce() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Path>> results = new ArrayList<>();
            for (int i = 0; i < 32; i++) {
                results.add(pool.submit(() -> cache.store(COVER, JPEG)));
            }
            for (Future<Path> result : results) {
                result.get(); // fails the test if any store threw
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(filesIn(directory)).hasSize(1);
        assertThat(Files.readAllBytes(cache.find(COVER).orElseThrow())).isEqualTo(JPEG.bytes());
    }

    @Test
    void reportsAFolderThatCannotBeCreated() throws IOException {
        Files.writeString(directory, "a file where the folder should be");

        assertThatThrownBy(() -> cache.store(COVER, JPEG))
                .isInstanceOf(UncheckedIOException.class)
                .hasMessageContaining("artwork");
    }

    private static List<Path> filesIn(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            return files.toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ArtworkImage image(byte[] bytes) {
        return ArtworkImage.fromBytes(bytes).orElseThrow();
    }
}
