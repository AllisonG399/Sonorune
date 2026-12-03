package com.sonorune.infrastructure.filesystem;

import com.sonorune.infrastructure.webscrobbler.receiver.WebhookSettings;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookToken;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Objects;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads and writes Sonorune's settings file, {@code sonorune.properties} (ADR 0008).
 *
 * <p>The file is created on first use. A missing or invalid value is <em>repaired</em> instead of
 * failing: an invalid token is replaced with a new one, and an invalid port falls back to the
 * default. Each repair is logged as a warning, without the value, and saved. Keys this class
 * doesn't know are kept, so settings added by later versions survive.
 *
 * <p>Every save is atomic: the new content is written to a temporary file that is then moved over
 * the old one, so a crash can never leave a half-written file. On systems with POSIX permissions
 * (macOS, Linux) the file is readable only by its owner, because it holds the webhook token.
 */
public final class SettingsStore {

    /** The settings file name inside the data directory. */
    public static final String FILE_NAME = "sonorune.properties";

    static final String TOKEN_KEY = "webhook.token";
    static final String PORT_KEY = "webhook.port";

    private static final Logger LOG = LoggerFactory.getLogger(SettingsStore.class);
    private static final String HEADER =
            "Sonorune settings. The webhook token is a secret: don't share this file.";

    private final Path file;
    // A private lock: `synchronized` methods would lock on `this`, which any caller holding the
    // store could also lock on (SpotBugs USO_UNSAFE_METHOD_SYNCHRONIZATION).
    private final Object lock = new Object();

    /**
     * Creates a store for the given file. Nothing is read or created yet.
     *
     * @param file the settings file
     * @throws NullPointerException if {@code file} is null
     */
    public SettingsStore(Path file) {
        this.file = Objects.requireNonNull(file, "file must not be null").toAbsolutePath();
    }

    /**
     * Creates a store for {@code sonorune.properties} in Sonorune's data directory.
     *
     * @param paths where Sonorune keeps its data
     * @return the store
     */
    public static SettingsStore inDataDirectoryOf(AppDataPaths paths) {
        return new SettingsStore(paths.dataDirectory().resolve(FILE_NAME));
    }

    /**
     * Loads the webhook settings, creating the file or repairing invalid values as needed.
     *
     * @return valid webhook settings; the same token every time unless it was invalid
     * @throws UncheckedIOException if the file can't be read or written
     */
    public WebhookSettings loadWebhookSettings() {
        synchronized (lock) {
            return loadOrRepair();
        }
    }

    private WebhookSettings loadOrRepair() {
        Properties properties = read();
        boolean changed = false;

        WebhookToken token;
        String storedToken = properties.getProperty(TOKEN_KEY);
        if (storedToken == null) {
            token = WebhookToken.generate();
            changed = true;
        } else {
            try {
                token = WebhookToken.of(storedToken.strip());
            } catch (IllegalArgumentException e) {
                LOG.warn(
                        "The webhook token in {} is invalid; generated a new one. Paste the new"
                                + " webhook URL into Web Scrobbler.",
                        file);
                token = WebhookToken.generate();
                changed = true;
            }
        }

        int port = WebhookSettings.DEFAULT_PORT;
        String storedPort = properties.getProperty(PORT_KEY);
        if (storedPort == null) {
            changed = true;
        } else {
            try {
                port = Integer.parseInt(storedPort.strip());
            } catch (NumberFormatException e) {
                port = -1;
            }
            if (!WebhookSettings.isValidPort(port)) {
                LOG.warn(
                        "The webhook port in {} is invalid; using {}.",
                        file,
                        WebhookSettings.DEFAULT_PORT);
                port = WebhookSettings.DEFAULT_PORT;
                changed = true;
            }
        }

        if (changed) {
            properties.setProperty(TOKEN_KEY, token.value());
            properties.setProperty(PORT_KEY, Integer.toString(port));
            write(properties);
        }
        return new WebhookSettings(token, port);
    }

    /**
     * Replaces the webhook token with a new one, for example if the old URL was shared by mistake.
     * The old URL stops working; the user must paste the new one into Web Scrobbler.
     *
     * @return the settings with the new token and the same port
     * @throws UncheckedIOException if the file can't be read or written
     */
    public WebhookSettings regenerateWebhookToken() {
        synchronized (lock) {
            WebhookSettings current = loadOrRepair();
            Properties properties = read();
            WebhookToken token = WebhookToken.generate();
            properties.setProperty(TOKEN_KEY, token.value());
            write(properties);
            LOG.info("Generated a new webhook token");
            return new WebhookSettings(token, current.port());
        }
    }

    private Properties read() {
        Properties properties = new Properties();
        if (Files.notExists(file)) {
            return properties;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
            return properties;
        } catch (IOException e) {
            throw new UncheckedIOException("could not read settings file " + file, e);
        }
    }

    private void write(Properties properties) {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Path directory = file.getParent(); // null only for a file at a filesystem root
            if (directory != null) {
                Files.createDirectories(directory);
            }
            try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                properties.store(writer, HEADER);
            }
            restrictToOwner(temporary);
            moveIntoPlace(temporary);
        } catch (IOException e) {
            throw new UncheckedIOException("could not write settings file " + file, e);
        }
    }

    private void moveIntoPlace(Path temporary) throws IOException {
        try {
            Files.move(
                    temporary,
                    file,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            // Rare (some network drives). A plain replace is still far better than writing in
            // place.
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void restrictToOwner(Path path) throws IOException {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
        }
    }
}
