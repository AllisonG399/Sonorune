package com.sonorune.app.config;

import com.sonorune.core.application.service.ArtworkService;
import com.sonorune.core.application.service.ListeningEventProcessor;
import com.sonorune.core.application.service.PlaybackTracker;
import com.sonorune.core.application.usecase.GetNowPlaying;
import com.sonorune.core.application.usecase.GetRecentPlays;
import com.sonorune.infrastructure.artwork.cache.FileArtworkCache;
import com.sonorune.infrastructure.artwork.provider.HttpArtworkProvider;
import com.sonorune.infrastructure.database.configuration.DatabaseMigrator;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import com.sonorune.infrastructure.database.repository.JdbcAlbumRepository;
import com.sonorune.infrastructure.database.repository.JdbcArtistRepository;
import com.sonorune.infrastructure.database.repository.JdbcListeningEventRepository;
import com.sonorune.infrastructure.database.repository.JdbcTrackRepository;
import com.sonorune.infrastructure.filesystem.AppDataPaths;
import com.sonorune.infrastructure.filesystem.SettingsStore;
import com.sonorune.infrastructure.webscrobbler.adapter.WebScrobblerAdapter;
import com.sonorune.infrastructure.webscrobbler.adapter.WebScrobblerSink;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerParser;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookReceiver;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookSettings;
import java.io.IOException;
import java.net.BindException;
import java.net.URI;
import java.time.Clock;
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
    private final Clock clock = Clock.systemUTC();
    private final PlaybackTracker playback = new PlaybackTracker(clock);
    private final ArtworkService artwork;
    private final SqliteConnectionFactory database;
    private final JdbcListeningEventRepository events;
    private final Object lock = new Object();
    private WebhookReceiver receiver; // guarded by lock

    /**
     * Creates the services for Sonorune's data in {@code paths}. Nothing is read or started yet.
     *
     * @param paths where Sonorune keeps its data
     */
    public AppServices(AppDataPaths paths) {
        this.paths = Objects.requireNonNull(paths, "paths must not be null");
        // Opens nothing yet: connections are made on first use, after start() has migrated.
        this.database = new SqliteConnectionFactory(paths.databaseFile());
        this.events = new JdbcListeningEventRepository(database, clock);
        // Building the service opens nothing; its download thread starts with the first cover.
        this.artwork =
                ArtworkService.create(
                        HttpArtworkProvider.create(),
                        FileArtworkCache.inDataDirectoryOf(paths),
                        clock);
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
     * Returns what is playing now, for the UI (M7) and the GitHub card (M9).
     *
     * @return the in-memory playback state
     */
    public PlaybackTracker playback() {
        return playback;
    }

    /**
     * Returns the use case that reads the five most recent plays, for the UI. Usable once {@link
     * #start()} has brought the database up to date.
     *
     * @return the use case
     */
    public GetRecentPlays recentPlays() {
        return new GetRecentPlays(events);
    }

    /**
     * Returns the use case that reads what is playing now, for the UI.
     *
     * @return the use case
     */
    public GetNowPlaying nowPlaying() {
        return new GetNowPlaying(playback);
    }

    /**
     * Returns the artwork service, for the UI (M7) and the GitHub card (M9).
     *
     * @return the service that finds cached or downloads missing covers
     */
    public ArtworkService artwork() {
        return artwork;
    }

    /**
     * Loads the settings, brings the database schema up to date, builds the processing chain
     * (parser → adapter → processor → JDBC repositories, with artwork fetched after each new play),
     * and starts the webhook receiver. Blocks while doing so.
     *
     * @return the webhook URL to show the user; contains the secret token, so never log it
     * @throws IOException if the receiver's port is in use ({@link BindException}) or files can't
     *     be read or written
     * @throws com.sonorune.core.ports.RepositoryException if the database can't be migrated
     */
    public URI start() throws IOException {
        LOG.info("Starting Sonorune with data in {}", paths.dataDirectory());
        WebhookSettings settings = SettingsStore.inDataDirectoryOf(paths).loadWebhookSettings();

        new DatabaseMigrator(database).migrate();

        ListeningEventProcessor processor =
                new ListeningEventProcessor(
                        new JdbcArtistRepository(database),
                        new JdbcAlbumRepository(database),
                        new JdbcTrackRepository(database),
                        events);
        // Observer: each newly saved play's cover is fetched in the background (ADR 0010).
        processor.addListener(artwork);
        WebScrobblerSink sink =
                new WebScrobblerSink(
                        new WebScrobblerParser(), new WebScrobblerAdapter(), processor, playback);

        WebhookReceiver created = new WebhookReceiver(settings, sink);
        created.start();
        synchronized (lock) {
            receiver = created;
        }
        return created.webhookUrl();
    }

    /**
     * Stops the webhook receiver, then the artwork downloads. Safe to call if {@link #start()}
     * failed or never ran.
     */
    @Override
    public void close() {
        synchronized (lock) {
            if (receiver != null) {
                receiver.close(); // first: no new plays, so no new downloads are queued
                receiver = null;
            }
        }
        artwork.close();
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
