package com.sonorune.infrastructure.filesystem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.ports.RepositoryException;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Uses a temporary data folder, never the user's. */
class JsonLinesPendingPlayStoreTest {

    private static final Instant START = Instant.ofEpochSecond(1_796_317_758L);

    @TempDir Path dataDirectory;

    private Path file() {
        return dataDirectory.resolve("Sonorune").resolve("pending-plays.jsonl");
    }

    private JsonLinesPendingPlayStore store() {
        return new JsonLinesPendingPlayStore(file());
    }

    @Test
    void hasNothingWaitingAtFirst() {
        assertThat(store().findAll()).isEmpty();
        assertThat(file()).doesNotExist();
    }

    @Test
    void keepsEveryDetailOfAPlay() {
        PlayReport full =
                new PlayReport(
                        "Bad at Love",
                        "Halsey",
                        Optional.of("hopeless fountain kingdom"),
                        Optional.of("Halsey"),
                        Optional.of(Duration.ofMillis(181_500)),
                        Optional.of(URI.create("https://lh3.googleusercontent.com/cover=w544")),
                        START,
                        Optional.of("youtube-music"));
        PlayReport minimal =
                new PlayReport(
                        "Tempo",
                        "Lizzo",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        START.plusSeconds(200),
                        Optional.empty());

        store().add(full);
        store().add(minimal);

        // A new store instance stands for a restart of the app.
        assertThat(store().findAll()).containsExactly(full, minimal);
    }

    @Test
    void keepsTextInAnyLanguage() {
        PlayReport play = play("夜に駆ける · Ébène «ß»", START);

        store().add(play);

        assertThat(store().findAll()).containsExactly(play);
    }

    @Test
    void forgetsSavedPlaysAndKeepsTheRest() {
        JsonLinesPendingPlayStore store = store();
        store.add(play("Hero", START));
        store.add(play("Chokehold", START.plusSeconds(300)));

        store.remove(List.of(play("Hero", START)));

        assertThat(store.findAll()).containsExactly(play("Chokehold", START.plusSeconds(300)));
    }

    @Test
    void deletesTheFileWhenNothingIsWaiting() {
        JsonLinesPendingPlayStore store = store();
        store.add(play("Hero", START));

        store.remove(List.of(play("Hero", START)));

        assertThat(file()).doesNotExist();
        assertThat(store.findAll()).isEmpty();
    }

    @Test
    void removesOnlyOneOfTwoEqualLines() {
        JsonLinesPendingPlayStore store = store();
        store.add(play("Hero", START));
        store.add(play("Hero", START));

        store.remove(List.of(play("Hero", START)));

        assertThat(store.findAll()).hasSize(1);
    }

    @Test
    void neverThrowsAwayALineItCantRead() throws IOException {
        JsonLinesPendingPlayStore store = store();
        store.add(play("Hero", START));
        Files.writeString(
                file(),
                "{this is not json\n{\"trackTitle\":\"No start time\",\"artistName\":\"X\"}\n",
                StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.APPEND);

        assertThat(store.findAll()).containsExactly(play("Hero", START)); // skipped when reading

        store.remove(List.of(play("Hero", START)));

        assertThat(Files.readAllLines(file(), StandardCharsets.UTF_8))
                .containsExactly(
                        "{this is not json",
                        "{\"trackTitle\":\"No start time\",\"artistName\":\"X\"}");
    }

    @Test
    void leavesNoTemporaryFileBehind() {
        JsonLinesPendingPlayStore store = store();
        store.add(play("Hero", START));
        store.add(play("Chokehold", START));

        store.remove(List.of(play("Hero", START)));

        assertThat(file().resolveSibling("pending-plays.jsonl.tmp")).doesNotExist();
    }

    @Test
    void ignoresBlankLines() throws IOException {
        JsonLinesPendingPlayStore store = store();
        store.add(play("Hero", START));
        Files.writeString(
                file(), "\n   \n", StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.APPEND);

        assertThat(store.findAll()).containsExactly(play("Hero", START));
    }

    @Test
    void reportsAFileThatCantBeRewrittenAndKeepsIt() throws IOException {
        JsonLinesPendingPlayStore store = store();
        store.add(play("Hero", START));
        store.add(play("Chokehold", START));
        Files.createDirectories(file().resolveSibling("pending-plays.jsonl.tmp")); // blocks it

        assertThatThrownBy(() -> store.remove(List.of(play("Hero", START))))
                .isInstanceOf(RepositoryException.class);
        assertThat(store.findAll()).hasSize(2); // nothing lost
    }

    @Test
    void reportsAFileThatCantBeWritten() throws IOException {
        Files.createDirectories(file()); // a folder where the file should be

        assertThatThrownBy(() -> store().add(play("Hero", START)))
                .isInstanceOf(RepositoryException.class);
    }

    @Test
    void reportsAFileThatCantBeRead() throws IOException {
        Files.createDirectories(file());

        assertThatThrownBy(() -> store().findAll()).isInstanceOf(RepositoryException.class);
    }

    @Test
    void usesTheFileInTheDataFolder() {
        AppDataPaths paths =
                new AppDataPaths(
                        "Linux",
                        java.util.Map.of("XDG_DATA_HOME", dataDirectory.toString()),
                        dataDirectory);

        JsonLinesPendingPlayStore.inDataDirectoryOf(paths).add(play("Hero", START));

        assertThat(paths.pendingPlaysFile()).exists();
    }

    private static PlayReport play(String title, Instant playedAt) {
        return new PlayReport(
                title,
                "Someone",
                Optional.empty(),
                Optional.empty(),
                Optional.of(Duration.ofSeconds(200)),
                Optional.empty(),
                playedAt,
                Optional.of("youtube-music"));
    }
}
