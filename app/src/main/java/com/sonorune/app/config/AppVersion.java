package com.sonorune.app.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sonorune's version, as the build wrote it into {@value #RESOURCE} from {@code gradle.properties}
 * (ADR 0018): for example {@code 0.1.0}, or {@code 0.1.0-SNAPSHOT} while developing.
 */
public final class AppVersion {

    static final String RESOURCE = "/sonorune-version.properties";
    static final String UNKNOWN = "unknown";

    private static final Logger LOG = LoggerFactory.getLogger(AppVersion.class);

    private AppVersion() {}

    /**
     * Returns Sonorune's version.
     *
     * @return the version, or {@value #UNKNOWN} if the build didn't record one
     */
    public static String current() {
        try (InputStream in = AppVersion.class.getResourceAsStream(RESOURCE)) {
            return from(in);
        } catch (IOException e) {
            LOG.warn("Couldn't read Sonorune's version", e);
            return UNKNOWN;
        }
    }

    /** Reads the version from the resource's content; package-private for tests. */
    static String from(InputStream in) throws IOException {
        if (in == null) {
            return UNKNOWN;
        }
        Properties properties = new Properties();
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        String version = properties.getProperty("version", "").strip();
        // An unfilled placeholder means the build step didn't run (for example, an IDE build).
        if (version.isEmpty() || version.contains("${")) {
            return UNKNOWN;
        }
        return version;
    }
}
