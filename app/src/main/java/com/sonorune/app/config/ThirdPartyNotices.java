package com.sonorune.app.config;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds the third-party notices that ship with the installed app (ADR 0018).
 *
 * <p>The build puts {@value #FILE_NAME} next to Sonorune's jars ({@code C:\Program
 * Files\Sonorune\app}). It is a plain-text copy of the repository's {@code THIRD-PARTY-NOTICES.md},
 * so Windows opens it in Notepad. When Sonorune runs from source, its classes aren't in a jar and
 * there is no such file: the Settings link is then hidden.
 */
public final class ThirdPartyNotices {

    /** The file's name in the installed app. */
    public static final String FILE_NAME = "THIRD-PARTY-NOTICES.txt";

    private static final Logger LOG = LoggerFactory.getLogger(ThirdPartyNotices.class);

    private ThirdPartyNotices() {}

    /**
     * Where the notices should be, judging by where Sonorune's classes were loaded from. Doesn't
     * touch the disk, so it is safe on the JavaFX thread; the file may still be missing.
     *
     * @return the expected file, or empty when Sonorune doesn't run from a jar
     */
    public static Optional<Path> expected() {
        CodeSource source = ThirdPartyNotices.class.getProtectionDomain().getCodeSource();
        if (source == null || source.getLocation() == null) {
            return Optional.empty();
        }
        try {
            return besideJar(Path.of(source.getLocation().toURI()));
        } catch (URISyntaxException | IllegalArgumentException e) {
            LOG.warn("Couldn't tell where Sonorune's classes are; no third-party notices link", e);
            return Optional.empty();
        }
    }

    /**
     * The notices file next to the given jar; package-private for tests.
     *
     * @param codeLocation where the classes were loaded from: a jar, or a folder from source
     * @return the file beside the jar, or empty when {@code codeLocation} isn't a jar
     */
    static Optional<Path> besideJar(Path codeLocation) {
        Path name = codeLocation.getFileName();
        Path folder = codeLocation.getParent();
        if (name == null || folder == null || !name.toString().endsWith(".jar")) {
            return Optional.empty();
        }
        return Optional.of(folder.resolve(FILE_NAME));
    }
}
