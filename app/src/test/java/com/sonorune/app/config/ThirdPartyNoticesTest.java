package com.sonorune.app.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ThirdPartyNoticesTest {

    @TempDir Path folder;

    @Test
    void theInstalledAppHasTheNoticesNextToItsJars() {
        Path jar = folder.resolve("app").resolve("app-0.1.0.jar");

        assertThat(ThirdPartyNotices.besideJar(jar))
                .contains(folder.resolve("app").resolve("THIRD-PARTY-NOTICES.txt"));
    }

    @Test
    void runningFromSourceHasNoNotices() {
        Path classes = folder.resolve("build").resolve("classes").resolve("java").resolve("main");

        assertThat(ThirdPartyNotices.besideJar(classes)).isEmpty();
    }

    @Test
    void aRootWithoutAFileNameHasNoNotices() {
        assertThat(ThirdPartyNotices.besideJar(folder.getRoot())).isEmpty();
    }

    @Test
    void testsRunFromClassFoldersSoNothingIsExpected() {
        // Gradle runs tests from build/classes, never from the jar.
        assertThat(ThirdPartyNotices.expected()).isEmpty();
    }
}
