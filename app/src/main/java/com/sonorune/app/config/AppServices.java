package com.sonorune.app.config;

import com.sonorune.infrastructure.database.configuration.DatabaseMigrator;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import com.sonorune.infrastructure.filesystem.AppDataPaths;
import com.sonorune.infrastructure.filesystem.SettingsStore;
import com.sonorune.infrastructure.webscrobbler.receiver.LoggingWebhookSink;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookReceiver;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookSettings;
import java.io.IOException;
import java.net.BindException;
import java.net.URI;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The composition root: the one place that creates Sonorune's services and connects them, by hand,
 * with constructor injection (no DI framework, per CLAUDE.md).
 *
 * <p>{@link #start()} does slow work (files, the database, opening a port) and must never run on
 * the JavaFX Application Thread.
 */
public final class AppServices implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(AppServices.class);

    private final AppDataPaths paths;
    private final Object lock = new Object();
    private WebhookReceiver receiver; // guarded by lock

    /**
     * Creates the services for Sonorune's data in {@code paths}. Nothing is read or started yet.
     *
     * @param paths where Sonorune keeps its data
     */
    public AppServices(AppDataPaths paths) {
        this.paths = Objects.requireNonNull(paths, "paths must not be null");
    }

    /**
     * Creates the services for the current user and operating system.
     *
     * @return the services
     */
    public static AppServices forCurrentSystem() {
        return new AppServices(AppDataPaths.forCurrentSystem());
    }

    /**
     * Loads the settings, brings the database schema up to date, and starts the webhook receiver.
     * Blocks while doing so.
     *
     * @return the webhook URL to show the user; contains the secret token, so never log it
     * @throws IOException if the receiver's port is in use ({@link BindException}) or files can't
     *     be read or written
     * @throws com.sonorune.core.ports.RepositoryException if the database can't be migrated
     */
    public URI start() throws IOException {
        LOG.info("Starting Sonorune with data in {}", paths.dataDirectory());
        WebhookSettings settings = SettingsStore.inDataDirectoryOf(paths).loadWebhookSettings();

        SqliteConnectionFactory database = new SqliteConnectionFactory(paths.databaseFile());
        new DatabaseMigrator(database).migrate();

        // M4: the receiver only logs what arrives. M5 replaces this sink with real processing.
        WebhookReceiver created = new WebhookReceiver(settings, new LoggingWebhookSink());
        created.start();
        synchronized (lock) {
            receiver = created;
        }
        return created.webhookUrl();
    }

    /** Stops the webhook receiver. Safe to call if {@link #start()} failed or never ran. */
    @Override
    public void close() {
        synchronized (lock) {
            if (receiver != null) {
                receiver.close();
                receiver = null;
            }
        }
    }

    /**
     * Turns a startup failure into a message for the window. Never includes the token.
     *
     * @param failure what {@link #start()} threw
     * @return a short explanation with what to do next
     */
    public static String describeStartupFailure(Throwable failure) {
        if (failure instanceof BindException) {
            return "The Web Scrobbler receiver couldn't start because its port is already in use."
                    + " Is Sonorune already running? If not, change webhook.port in"
                    + " sonorune.properties and restart.";
        }
        return "Sonorune couldn't start the Web Scrobbler receiver. Plays won't be recorded until"
                + " this is fixed; see the log for details.";
    }
}
