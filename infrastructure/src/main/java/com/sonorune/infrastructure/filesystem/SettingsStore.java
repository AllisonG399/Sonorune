package com.sonorune.infrastructure.filesystem;

import com.sonorune.core.domain.model.CardDestination;
import com.sonorune.core.domain.model.CardSetup;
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
import java.util.Optional;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads and writes Sonorune's settings file, {@code sonorune.properties}: the webhook settings (ADR
 * 0008) and the background settings (ADR 0012).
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
    static final String RUN_IN_BACKGROUND_KEY = "background.enabled";
    static final String REMIND_ON_CLOSE_KEY = "background.remindOnClose";
    static final String TRAY_HINT_SHOWN_KEY = "background.trayHintShown";
    static final String CARD_ENABLED_KEY = "card.enabled";
    static final String CARD_OWNER_KEY = "card.owner";
    static final String CARD_REPOSITORY_KEY = "card.repository";
    static final String CARD_PATH_KEY = "card.path";
    static final String CARD_BRANCH_KEY = "card.branch";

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

    /**
     * Loads the background settings. A missing value takes its default; an invalid one (anything
     * but {@code true} or {@code false}) is logged, replaced with its default, and saved.
     *
     * @return the settings; {@link BackgroundSettings#DEFAULTS} for a new installation
     * @throws UncheckedIOException if the file can't be read or written
     */
    public BackgroundSettings loadBackgroundSettings() {
        synchronized (lock) {
            Properties properties = read();
            BackgroundSettings defaults = BackgroundSettings.DEFAULTS;
            boolean[] repaired = {false};
            BackgroundSettings settings =
                    new BackgroundSettings(
                            flag(
                                    properties,
                                    RUN_IN_BACKGROUND_KEY,
                                    defaults.runInBackground(),
                                    repaired),
                            flag(
                                    properties,
                                    REMIND_ON_CLOSE_KEY,
                                    defaults.remindOnClose(),
                                    repaired),
                            flag(
                                    properties,
                                    TRAY_HINT_SHOWN_KEY,
                                    defaults.trayHintShown(),
                                    repaired));
            if (repaired[0]) {
                store(properties, settings);
                write(properties);
            }
            return settings;
        }
    }

    /**
     * Saves the background settings, keeping every other setting as it is.
     *
     * @param settings the settings to save
     * @throws NullPointerException if {@code settings} is null
     * @throws UncheckedIOException if the file can't be read or written
     */
    public void saveBackgroundSettings(BackgroundSettings settings) {
        Objects.requireNonNull(settings, "settings must not be null");
        synchronized (lock) {
            Properties properties = read();
            store(properties, settings);
            write(properties);
        }
    }

    /**
     * Loads the GitHub card's settings (ADR 0007). The token isn't here; it is in the system's
     * secure storage (ADR 0017). A destination that isn't valid is logged and treated as not set.
     *
     * @return the settings; {@link CardSetup#OFF} for a new installation
     * @throws UncheckedIOException if the file can't be read
     */
    public CardSetup loadCardSetup() {
        synchronized (lock) {
            Properties properties = read();
            boolean enabled = flag(properties, CARD_ENABLED_KEY, false, new boolean[1]);
            String owner = properties.getProperty(CARD_OWNER_KEY);
            String repository = properties.getProperty(CARD_REPOSITORY_KEY);
            if (owner == null || repository == null) {
                return new CardSetup(enabled, Optional.empty());
            }
            try {
                return new CardSetup(
                        enabled,
                        Optional.of(
                                new CardDestination(
                                        owner,
                                        repository,
                                        properties.getProperty(
                                                CARD_PATH_KEY, CardDestination.DEFAULT_PATH),
                                        properties.getProperty(
                                                CARD_BRANCH_KEY, CardDestination.DEFAULT_BRANCH))));
            } catch (IllegalArgumentException e) {
                LOG.warn("The GitHub card's repository in {} isn't valid; enter it again", file);
                return new CardSetup(enabled, Optional.empty());
            }
        }
    }

    /**
     * Saves the GitHub card's settings, keeping every other setting as it is.
     *
     * @param setup the settings
     * @throws NullPointerException if {@code setup} is null
     * @throws UncheckedIOException if the file can't be read or written
     */
    public void saveCardSetup(CardSetup setup) {
        Objects.requireNonNull(setup, "setup must not be null");
        synchronized (lock) {
            Properties properties = read();
            properties.setProperty(CARD_ENABLED_KEY, Boolean.toString(setup.enabled()));
            if (setup.destination().isPresent()) {
                CardDestination destination = setup.destination().get();
                properties.setProperty(CARD_OWNER_KEY, destination.owner());
                properties.setProperty(CARD_REPOSITORY_KEY, destination.repository());
                properties.setProperty(CARD_PATH_KEY, destination.path());
                properties.setProperty(CARD_BRANCH_KEY, destination.branch());
            } else {
                properties.remove(CARD_OWNER_KEY);
                properties.remove(CARD_REPOSITORY_KEY);
                properties.remove(CARD_PATH_KEY);
                properties.remove(CARD_BRANCH_KEY);
            }
            write(properties);
        }
    }

    private static void store(Properties properties, BackgroundSettings settings) {
        properties.setProperty(RUN_IN_BACKGROUND_KEY, Boolean.toString(settings.runInBackground()));
        properties.setProperty(REMIND_ON_CLOSE_KEY, Boolean.toString(settings.remindOnClose()));
        properties.setProperty(TRAY_HINT_SHOWN_KEY, Boolean.toString(settings.trayHintShown()));
    }

    private boolean flag(Properties properties, String key, boolean fallback, boolean[] repaired) {
        String stored = properties.getProperty(key);
        if (stored == null) {
            return fallback;
        }
        String value = stored.strip();
        if (value.equalsIgnoreCase("true")) {
            return true;
        }
        if (value.equalsIgnoreCase("false")) {
            return false;
        }
        LOG.warn("The setting {} in {} isn't true or false; using {}.", key, file, fallback);
        repaired[0] = true;
        return fallback;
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
