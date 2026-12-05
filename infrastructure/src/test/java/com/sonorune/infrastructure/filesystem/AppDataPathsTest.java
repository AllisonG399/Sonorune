package com.sonorune.infrastructure.filesystem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AppDataPathsTest {

    // Nothing is created on disk, so a relative fake home is fine.
    private static final Path HOME = Path.of("home", "test");

    // @TempDir is always a real absolute path on the machine running the test (C:\... on
    // Windows, /tmp/... on Linux), so it works as an "absolute" environment value everywhere.
    @TempDir Path absoluteDir;

    // --- Windows ---

    @Test
    void windowsUsesLocalAppData() {
        AppDataPaths paths =
                new AppDataPaths(
                        "Windows 11", Map.of("LOCALAPPDATA", absoluteDir.toString()), HOME);

        assertThat(paths.dataDirectory()).isEqualTo(absoluteDir.resolve("Sonorune"));
    }

    @Test
    void windowsFallsBackToTheHomeDirectory() {
        AppDataPaths paths = new AppDataPaths("Windows 11", Map.of(), HOME);

        assertThat(paths.dataDirectory())
                .isEqualTo(HOME.resolve("AppData").resolve("Local").resolve("Sonorune"));
    }

    @Test
    void windowsIgnoresABlankLocalAppData() {
        AppDataPaths paths = new AppDataPaths("Windows 11", Map.of("LOCALAPPDATA", " "), HOME);

        assertThat(paths.dataDirectory())
                .isEqualTo(HOME.resolve("AppData").resolve("Local").resolve("Sonorune"));
    }

    // --- macOS ---

    @Test
    void macUsesApplicationSupport() {
        AppDataPaths paths = new AppDataPaths("Mac OS X", Map.of(), HOME);

        assertThat(paths.dataDirectory())
                .isEqualTo(
                        HOME.resolve("Library").resolve("Application Support").resolve("Sonorune"));
    }

    // --- Linux ---

    @Test
    void linuxUsesXdgDataHome() {
        AppDataPaths paths =
                new AppDataPaths("Linux", Map.of("XDG_DATA_HOME", absoluteDir.toString()), HOME);

        assertThat(paths.dataDirectory()).isEqualTo(absoluteDir.resolve("sonorune"));
    }

    @Test
    void linuxIgnoresARelativeXdgDataHome() {
        AppDataPaths paths =
                new AppDataPaths("Linux", Map.of("XDG_DATA_HOME", "relative/dir"), HOME);

        assertThat(paths.dataDirectory())
                .isEqualTo(HOME.resolve(".local").resolve("share").resolve("sonorune"));
    }

    @Test
    void linuxFallsBackToLocalShare() {
        AppDataPaths paths = new AppDataPaths("Linux", Map.of(), HOME);

        assertThat(paths.dataDirectory())
                .isEqualTo(HOME.resolve(".local").resolve("share").resolve("sonorune"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"FreeBSD", "SunOS", "unknown"})
    void otherSystemsUseTheLinuxRules(String osName) {
        AppDataPaths paths = new AppDataPaths(osName, Map.of(), HOME);

        assertThat(paths.dataDirectory())
                .isEqualTo(HOME.resolve(".local").resolve("share").resolve("sonorune"));
    }

    // --- shared ---

    @ParameterizedTest
    @ValueSource(strings = {"Windows 11", "Mac OS X", "Linux"})
    void databaseFileIsInsideTheDataDirectory(String osName) {
        AppDataPaths paths = new AppDataPaths(osName, Map.of(), HOME);

        assertThat(paths.databaseFile()).isEqualTo(paths.dataDirectory().resolve("sonorune.db"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Windows 11", "Mac OS X", "Linux"})
    void artworkCacheIsInsideTheDataDirectory(String osName) {
        AppDataPaths paths = new AppDataPaths(osName, Map.of(), HOME);

        assertThat(paths.artworkCacheDirectory())
                .isEqualTo(paths.dataDirectory().resolve("artwork"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Windows 11", "Mac OS X", "Linux"})
    void logsAreInsideTheDataDirectory(String osName) {
        AppDataPaths paths = new AppDataPaths(osName, Map.of(), HOME);

        assertThat(paths.logDirectory()).isEqualTo(paths.dataDirectory().resolve("logs"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Windows 11", "Mac OS X", "Linux"})
    void pendingPlaysAreInsideTheDataDirectory(String osName) {
        AppDataPaths paths = new AppDataPaths(osName, Map.of(), HOME);

        assertThat(paths.pendingPlaysFile())
                .isEqualTo(paths.dataDirectory().resolve("pending-plays.jsonl"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Windows 11", "Mac OS X", "Linux"})
    void backupsAreInsideTheDataDirectory(String osName) {
        AppDataPaths paths = new AppDataPaths(osName, Map.of(), HOME);

        assertThat(paths.backupDirectory()).isEqualTo(paths.dataDirectory().resolve("backups"));
    }

    @Test
    void forCurrentSystemReturnsAnAbsoluteDirectory() {
        // Smoke test with the real machine's values; the exact path depends on the OS.
        assertThat(AppDataPaths.forCurrentSystem().dataDirectory()).isAbsolute();
    }

    @Test
    void rejectsNullArguments() {
        assertThatThrownBy(() -> new AppDataPaths(null, Map.of(), HOME))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new AppDataPaths("Linux", null, HOME))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new AppDataPaths("Linux", Map.of(), null))
                .isInstanceOf(NullPointerException.class);
    }
}
