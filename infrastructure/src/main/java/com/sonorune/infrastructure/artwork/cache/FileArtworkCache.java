package com.sonorune.infrastructure.artwork.cache;

import com.sonorune.core.domain.model.ArtworkImage;
import com.sonorune.core.domain.model.ImageFormat;
import com.sonorune.core.ports.ArtworkCache;
import com.sonorune.infrastructure.filesystem.AppDataPaths;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;

/**
 * Keeps downloaded album artwork as files in one folder (ADR 0010).
 *
 * <p>Each file is named by the SHA-256 hash of its URL, plus {@code .jpg} or {@code .png}, for
 * example {@code 3f2a…c9.jpg}. The same URL always maps to the same file, however many tracks use
 * it, and the name is always a valid file name on every operating system, whatever the URL
 * contains. It also doesn't reveal which song a file belongs to.
 *
 * <p>Writes are atomic: the image goes to a temporary file in the same folder, which is then moved
 * over the final name, so a crash never leaves a half-written cover. Every cover is kept; deleting
 * the folder is safe.
 *
 * <p>Stores are serialized, and a cover whose file already has the same bytes isn't rewritten. On
 * Windows, replacing a file fails while another thread is replacing it too, or while the window is
 * reading it, so files are touched as rarely as possible.
 */
public final class FileArtworkCache implements ArtworkCache {

    private final Path directory;
    private final Object lock = new Object();

    /**
     * Creates a cache in {@code directory}. The folder is created when the first cover is stored.
     *
     * @param directory where the covers are kept
     * @throws NullPointerException if {@code directory} is null
     */
    public FileArtworkCache(Path directory) {
        this.directory =
                Objects.requireNonNull(directory, "directory must not be null").toAbsolutePath();
    }

    /**
     * Creates the cache in Sonorune's artwork folder.
     *
     * @param paths where Sonorune keeps its data
     * @return the cache
     */
    public static FileArtworkCache inDataDirectoryOf(AppDataPaths paths) {
        return new FileArtworkCache(paths.artworkCacheDirectory());
    }

    @Override
    public Optional<Path> find(URI url) {
        String name = fileNameFor(url);
        for (ImageFormat format : ImageFormat.values()) {
            Path file = fileFor(name, format);
            if (Files.isRegularFile(file)) {
                return Optional.of(file);
            }
        }
        return Optional.empty();
    }

    @Override
    public Path store(URI url, ArtworkImage image) {
        Objects.requireNonNull(image, "image must not be null");
        String name = fileNameFor(url);
        Path target = fileFor(name, image.format());
        synchronized (lock) {
            return storeLocked(name, target, image);
        }
    }

    private Path storeLocked(String name, Path target, ArtworkImage image) {
        try {
            if (hasSameBytes(target, image)) {
                deleteOtherFormats(name, image.format());
                return target; // already stored: don't touch a file the UI may be reading
            }
            Files.createDirectories(directory);
            // A unique temporary name, so two threads storing at once never share a file.
            Path temporary = Files.createTempFile(directory, name, ".tmp");
            try {
                Files.write(temporary, image.bytes());
                moveIntoPlace(temporary, target);
            } finally {
                Files.deleteIfExists(temporary); // only left over if the move failed
            }
            deleteOtherFormats(name, image.format()); // a URL now serving PNG instead of JPEG
            return target;
        } catch (IOException e) {
            throw new UncheckedIOException("could not store artwork in " + directory, e);
        }
    }

    /**
     * Returns the file name (without extension) for {@code url}: the SHA-256 of its text, as 64
     * lowercase hex characters.
     */
    static String fileNameFor(URI url) {
        Objects.requireNonNull(url, "url must not be null");
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-256")
                            .digest(url.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            // Every Java runtime must provide SHA-256, so this can't happen.
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static boolean hasSameBytes(Path file, ArtworkImage image) throws IOException {
        return Files.isRegularFile(file)
                && Files.size(file) == image.size()
                && Arrays.equals(Files.readAllBytes(file), image.bytes());
    }

    private Path fileFor(String name, ImageFormat format) {
        return directory.resolve(name + "." + format.fileExtension());
    }

    private void deleteOtherFormats(String name, ImageFormat kept) throws IOException {
        for (ImageFormat format : ImageFormat.values()) {
            if (format != kept) {
                Files.deleteIfExists(fileFor(name, format));
            }
        }
    }

    private static void moveIntoPlace(Path temporary, Path target) throws IOException {
        try {
            Files.move(
                    temporary,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
