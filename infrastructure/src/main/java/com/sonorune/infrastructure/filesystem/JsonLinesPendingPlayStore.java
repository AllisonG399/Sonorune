package com.sonorune.infrastructure.filesystem;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.ports.PendingPlayStore;
import com.sonorune.core.ports.RepositoryException;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps plays that couldn't be saved yet in a small text file, one JSON object per line ({@code
 * pending-plays.jsonl} in the data folder, M8).
 *
 * <p>Deliberately simple, because it is the fallback when the database fails: adding a play appends
 * one line and forces it to disk before returning. Removing plays rewrites the file through a
 * temporary file and an atomic move, so a crash never leaves it half-written; the file is deleted
 * when nothing is waiting any more.
 *
 * <p>A line that can't be read (for example, edited by hand) is never thrown away: it is logged,
 * skipped by {@link #findAll()}, and kept as it is when the file is rewritten.
 *
 * <p>Thread-safe within one process; only one Sonorune runs at a time (ADR 0014).
 */
public final class JsonLinesPendingPlayStore implements PendingPlayStore {

    private static final Logger LOG = LoggerFactory.getLogger(JsonLinesPendingPlayStore.class);

    private final Path file;
    private final Object lock = new Object();
    private final JsonMapper mapper =
            JsonMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();

    /**
     * Creates a store for {@code file}. Nothing is read or created yet.
     *
     * @param file the pending plays file
     * @throws NullPointerException if {@code file} is null
     */
    public JsonLinesPendingPlayStore(Path file) {
        this.file = Objects.requireNonNull(file, "file must not be null").toAbsolutePath();
    }

    /**
     * Creates a store for {@code pending-plays.jsonl} in Sonorune's data folder.
     *
     * @param paths where Sonorune keeps its data
     * @return the store
     */
    public static JsonLinesPendingPlayStore inDataDirectoryOf(AppDataPaths paths) {
        return new JsonLinesPendingPlayStore(paths.pendingPlaysFile());
    }

    @Override
    public void add(PlayReport play) {
        Objects.requireNonNull(play, "play must not be null");
        byte[] line = (toJson(play) + "\n").getBytes(StandardCharsets.UTF_8);
        synchronized (lock) {
            try {
                Path directory = file.getParent();
                if (directory != null) {
                    Files.createDirectories(directory);
                }
                try (FileChannel channel =
                        FileChannel.open(
                                file,
                                StandardOpenOption.CREATE,
                                StandardOpenOption.WRITE,
                                StandardOpenOption.APPEND)) {
                    ByteBuffer buffer = ByteBuffer.wrap(line);
                    while (buffer.hasRemaining()) {
                        channel.write(buffer);
                    }
                    channel.force(true); // on disk before the webhook gets its reply
                }
            } catch (IOException e) {
                throw new RepositoryException("could not keep a play in " + file, e);
            }
        }
    }

    @Override
    public List<PlayReport> findAll() {
        synchronized (lock) {
            List<PlayReport> plays = new ArrayList<>();
            for (String line : readLines()) {
                parse(line).ifPresent(plays::add);
            }
            return plays;
        }
    }

    @Override
    public void remove(Collection<PlayReport> plays) {
        Objects.requireNonNull(plays, "plays must not be null");
        synchronized (lock) {
            List<PlayReport> toRemove = new ArrayList<>(plays);
            List<String> kept = new ArrayList<>();
            for (String line : readLines()) {
                Optional<PlayReport> play = parse(line);
                if (play.isPresent() && toRemove.remove(play.get())) {
                    continue; // saved now: forget it
                }
                kept.add(line); // still waiting, or unreadable: never thrown away
            }
            write(kept);
        }
    }

    private List<String> readLines() {
        if (Files.notExists(file)) {
            return List.of();
        }
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                    .filter(line -> !line.isBlank())
                    .toList();
        } catch (IOException e) {
            throw new RepositoryException("could not read the waiting plays in " + file, e);
        }
    }

    private void write(List<String> lines) {
        try {
            if (lines.isEmpty()) {
                Files.deleteIfExists(file);
                return;
            }
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temporary, lines, StandardCharsets.UTF_8);
            try {
                Files.move(
                        temporary,
                        file,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new RepositoryException("could not update the waiting plays in " + file, e);
        }
    }

    private String toJson(PlayReport play) {
        Line line =
                new Line(
                        play.trackTitle(),
                        play.artistName(),
                        play.albumTitle().orElse(null),
                        play.albumArtistName().orElse(null),
                        play.duration().map(Duration::toMillis).orElse(null),
                        play.artworkUrl().map(URI::toString).orElse(null),
                        play.playedAt().toString(),
                        play.source().orElse(null));
        return mapper.writeValueAsString(line);
    }

    private Optional<PlayReport> parse(String json) {
        try {
            Line line = mapper.readValue(json, Line.class);
            if (line.playedAt() == null) {
                throw new IllegalArgumentException("the line has no start time");
            }
            return Optional.of(
                    new PlayReport(
                            line.trackTitle(),
                            line.artistName(),
                            Optional.ofNullable(line.albumTitle()),
                            Optional.ofNullable(line.albumArtistName()),
                            Optional.ofNullable(line.durationMillis()).map(Duration::ofMillis),
                            Optional.ofNullable(line.artworkUrl()).map(URI::create),
                            Instant.parse(line.playedAt()),
                            Optional.ofNullable(line.source())));
        } catch (JacksonException
                | InvalidMetadataException
                | IllegalArgumentException
                | DateTimeParseException e) {
            LOG.warn("Kept an unreadable line in {} as it is: {}", file, e.getMessage());
            return Optional.empty();
        }
    }

    /** One line of the file: a play in plain JSON types. */
    record Line(
            String trackTitle,
            String artistName,
            String albumTitle,
            String albumArtistName,
            Long durationMillis,
            String artworkUrl,
            String playedAt,
            String source) {}
}
