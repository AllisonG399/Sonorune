package com.sonorune.app.config;

import com.sonorune.core.application.service.ArtworkService;
import com.sonorune.core.application.service.ListeningEventProcessor;
import com.sonorune.core.application.service.PlayListener;
import com.sonorune.core.application.service.PlayRecorder;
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
import com.sonorune.infrastructure.filesystem.BackgroundSettings;
import com.sonorune.infrastructure.filesystem.JsonLinesPendingPlayStore;
import com.sonorune.infrastructure.filesystem.SettingsStore;
import com.sonorune.infrastructure.webscrobbler.adapter.WebScrobblerAdapter;
import com.sonorune.infrastructure.webscrobbler.adapter.WebScrobblerSink;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerParser;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookReceiver;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookSettings;
import java.io.IOException;
import java.net.BindException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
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
    private static final long RETRY_INTERVAL_MINUTES = 5;

    private final AppDataPaths paths;
    private final Clock clock = Clock.systemUTC();
    private final PlaybackTracker playback = new PlaybackTracker(clock);
    private final ArtworkService artwork;
    private final SqliteConnectionFactory database;
    private final JdbcListeningEventRepository events;
    private final List<PlayListener> playListeners = new CopyOnWriteArrayList<>();
    // Saves plays that had to wait (M8); a daemon thread, so it never keeps the app alive.
    private final ScheduledExecutorService retries =
            Executors.newSingleThreadScheduledExecutor(
                    Thread.ofPlatform().name("sonorune-retry").daemon().factory());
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
     * Registers a listener to be told about every new play once {@link #start()} has run, for
     * example to refresh the window (Observer). Like every {@link PlayListener}, it is called on
     * the webhook thread and must return quickly.
     *
     * @param listener the listener
     * @throws NullPointerException if {@code listener} is null
     * @throws IllegalStateException if {@link #start()} has already run
     */
    public void addPlayListener(PlayListener listener) {
        Objects.requireNonNull(listener, "listener must not be null");
        synchronized (lock) {
            if (receiver != null) {
                throw new IllegalStateException("add play listeners before start()");
            }
            playListeners.add(listener);
        }
    }

    /**
     * Returns the folder with Sonorune's log files (ADR 0013).
     *
     * @return the log folder; it may not exist yet
     */
    public Path logDirectory() {
        return paths.logDirectory();
    }

    /**
     * Reads the background settings (ADR 0012). Reads a file: never call it on the JavaFX
     * Application Thread.
     *
     * @return the saved settings, or the defaults on first start
     * @throws java.io.UncheckedIOException if the settings file can't be read or written
     */
    public BackgroundSettings loadBackgroundSettings() {
        return SettingsStore.inDataDirectoryOf(paths).loadBackgroundSettings();
    }

    /**
     * Saves the background settings, keeping the other settings. Writes a file: never call it on
     * the JavaFX Application Thread.
     *
     * @param settings the settings to save
     * @throws java.io.UncheckedIOException if the settings file can't be written
     */
    public void saveBackgroundSettings(BackgroundSettings settings) {
        SettingsStore.inDataDirectoryOf(paths).saveBackgroundSettings(settings);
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
     * (parser → adapter → recorder → processor → JDBC repositories, with artwork fetched after each
     * new play), saves plays that were kept waiting during an earlier run and schedules further
     * retries every few minutes, and starts the webhook receiver. Blocks while doing so.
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
        // Then the UI's listeners, so a new play's cover download is already queued.
        playListeners.forEach(processor::addListener);
        // Never lose a scrobble (M8): a play the history can't take now is kept and saved later.
        PlayRecorder recorder =
                new PlayRecorder(processor, JsonLinesPendingPlayStore.inDataDirectoryOf(paths));
        recorder.retryPending(); // plays kept during an earlier run
        retries.scheduleWithFixedDelay(
                recorder::retryPending,
                RETRY_INTERVAL_MINUTES,
                RETRY_INTERVAL_MINUTES,
                TimeUnit.MINUTES);
        WebScrobblerSink sink =
                new WebScrobblerSink(
                        new WebScrobblerParser(), new WebScrobblerAdapter(), recorder, playback);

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
        retries.shutdownNow();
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
            // Only one Sonorune runs at a time (SingleInstance), so another program has the port.
            return "The Web Scrobbler receiver couldn't start because another program is using its"
                    + " port. Change webhook.port in sonorune.properties, restart Sonorune, and"
                    + " paste the new webhook URL into Web Scrobbler.";
        }
        return "Sonorune couldn't start the Web Scrobbler receiver. Plays won't be recorded until"
                + " this is fixed. Settings → Open log folder has the details.";
    }
}
