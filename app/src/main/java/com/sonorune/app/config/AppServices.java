package com.sonorune.app.config;

import com.sonorune.core.application.service.ArtworkService;
import com.sonorune.core.application.service.CardPublishingService;
import com.sonorune.core.application.service.ListeningEventProcessor;
import com.sonorune.core.application.service.PlayListener;
import com.sonorune.core.application.service.PlayRecorder;
import com.sonorune.core.application.service.PlaybackTracker;
import com.sonorune.core.application.usecase.BuildMusicCard;
import com.sonorune.core.application.usecase.GetNowPlaying;
import com.sonorune.core.application.usecase.GetRecentPlays;
import com.sonorune.core.domain.model.CardSetup;
import com.sonorune.core.domain.model.CardStatus;
import com.sonorune.core.domain.model.CardToken;
import com.sonorune.core.ports.CardTokenStore;
import com.sonorune.infrastructure.artwork.cache.FileArtworkCache;
import com.sonorune.infrastructure.artwork.provider.HttpArtworkProvider;
import com.sonorune.infrastructure.database.configuration.DatabaseBackup;
import com.sonorune.infrastructure.database.configuration.DatabaseMigrator;
import com.sonorune.infrastructure.database.configuration.DatabaseSetup;
import com.sonorune.infrastructure.database.configuration.DatabaseStatus;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import com.sonorune.infrastructure.database.repository.JdbcAlbumRepository;
import com.sonorune.infrastructure.database.repository.JdbcArtistRepository;
import com.sonorune.infrastructure.database.repository.JdbcListeningEventRepository;
import com.sonorune.infrastructure.database.repository.JdbcTrackRepository;
import com.sonorune.infrastructure.filesystem.AppDataPaths;
import com.sonorune.infrastructure.filesystem.BackgroundSettings;
import com.sonorune.infrastructure.filesystem.JsonLinesPendingPlayStore;
import com.sonorune.infrastructure.filesystem.SettingsStore;
import com.sonorune.infrastructure.github.GitHubContentsPublisher;
import com.sonorune.infrastructure.github.KeyringCardTokenStore;
import com.sonorune.infrastructure.github.SvgCardRenderer;
import com.sonorune.infrastructure.webscrobbler.adapter.WebScrobblerAdapter;
import com.sonorune.infrastructure.webscrobbler.adapter.WebScrobblerSink;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerParser;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookReceiver;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookSettings;
import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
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
    private final List<Consumer<DatabaseStatus>> databaseListeners = new CopyOnWriteArrayList<>();
    private final DatabaseSetup databaseSetup;
    private volatile DatabaseStatus databaseStatus = DatabaseStatus.READY;
    private volatile PlayRecorder recorder; // set by start()
    // The GitHub card (ADR 0007): its own thread, so it can never slow down or break recording.
    private final CardTokenStore cardTokens = KeyringCardTokenStore.forThisComputer();
    private final CardPublishingService card;
    private final BuildMusicCard cardBuilder;
    private final SvgCardRenderer cardRenderer;
    private final ScheduledExecutorService cardScheduler =
            Executors.newSingleThreadScheduledExecutor(
                    Thread.ofPlatform().name("sonorune-card").daemon().factory());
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
        this.cardBuilder = new BuildMusicCard(events, playback);
        this.cardRenderer = new SvgCardRenderer(this::cachedCoverBytes, readLogo());
        this.card =
                new CardPublishingService(
                        cardBuilder,
                        cardRenderer,
                        GitHubContentsPublisher.create(),
                        cardTokens,
                        clock);
        this.databaseSetup =
                new DatabaseSetup(
                        database,
                        new DatabaseMigrator(database),
                        new DatabaseBackup(database, paths.backupDirectory(), clock));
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
     * Registers a listener to be told whether the listening history can be used (ADR 0016): once
     * during {@link #start()}, and again whenever that changes. Called on a background thread.
     *
     * @param listener the listener
     * @throws NullPointerException if {@code listener} is null
     * @throws IllegalStateException if {@link #start()} has already run
     */
    public void addDatabaseStatusListener(Consumer<DatabaseStatus> listener) {
        Objects.requireNonNull(listener, "listener must not be null");
        synchronized (lock) {
            if (receiver != null) {
                throw new IllegalStateException("add database listeners before start()");
            }
            databaseListeners.add(listener);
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
     * Loads the settings, checks and upgrades the database (reported to the database status
     * listeners, never thrown: plays are received even when the history can't be used, ADR 0016),
     * builds the processing chain (parser → adapter → recorder → processor → JDBC repositories,
     * with artwork fetched after each new play), saves plays that were kept waiting during an
     * earlier run and schedules further retries every few minutes, and starts the webhook receiver.
     * Blocks while doing so.
     *
     * @return the webhook URL to show the user; contains the secret token, so never log it
     * @throws IOException if the receiver's port is in use ({@link BindException}) or files can't
     *     be read or written
     */
    public URI start() throws IOException {
        LOG.info("Starting Sonorune with data in {}", paths.dataDirectory());
        WebhookSettings settings = SettingsStore.inDataDirectoryOf(paths).loadWebhookSettings();

        // Check, back up, and migrate. Whatever is found, plays are still received: if the history
        // can't be used, they wait as pending plays (ADR 0015, ADR 0016).
        applyDatabaseStatus(databaseSetup.prepare());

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
        PlayRecorder playRecorder =
                new PlayRecorder(processor, JsonLinesPendingPlayStore.inDataDirectoryOf(paths));
        recorder = playRecorder;
        if (databaseStatus.isReady()) {
            playRecorder.retryPending(); // plays kept during an earlier run
        }
        retries.scheduleWithFixedDelay(
                this::retryNow, RETRY_INTERVAL_MINUTES, RETRY_INTERVAL_MINUTES, TimeUnit.MINUTES);
        WebScrobblerSink sink =
                new WebScrobblerSink(
                        new WebScrobblerParser(),
                        new WebScrobblerAdapter(),
                        playRecorder,
                        playback);

        // Check the card once a minute; it publishes only when on, set up, and changed (ADR 0007).
        cardScheduler.scheduleWithFixedDelay(
                () -> onCardThread(card::tick), 1, 1, TimeUnit.MINUTES);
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
        cardScheduler.shutdownNow();
        artwork.close();
    }

    /**
     * Checks a history that couldn't be used again, and saves waiting plays once it can (ADR 0015,
     * ADR 0016). Runs every few minutes; package-private so tests can run it at once.
     */
    void retryNow() {
        try {
            if (!databaseStatus.isReady()) {
                applyDatabaseStatus(databaseSetup.prepare());
            }
            PlayRecorder current = recorder;
            if (databaseStatus.isReady() && current != null) {
                current.retryPending();
            }
        } catch (RuntimeException e) {
            // A scheduled task that throws is never run again: log and keep the schedule alive.
            LOG.error("Checking the listening history again failed", e);
        }
    }

    private void applyDatabaseStatus(DatabaseStatus status) {
        DatabaseStatus previous = databaseStatus;
        if (status.isReady()) {
            database.reopen();
            if (!previous.isReady()) {
                LOG.info("The listening history can be used again");
            }
        } else {
            // Keep the repositories out: nothing is written to a damaged or missing history.
            database.close(status.state().name().toLowerCase(Locale.ROOT));
            LOG.error(
                    "The listening history can't be used ({}); new plays wait as pending plays",
                    status.detail());
        }
        databaseStatus = status;
        for (Consumer<DatabaseStatus> listener : databaseListeners) {
            try {
                listener.accept(status);
            } catch (RuntimeException e) {
                LOG.error("A database status listener failed", e);
            }
        }
    }

    // --- the GitHub card (ADR 0007, M9) ---

    /**
     * Reads the card's saved settings (ADR 0007). Reads a file: never call it on the JavaFX
     * Application Thread.
     *
     * @return the settings; off and unset on first start
     */
    public CardSetup loadCardSetup() {
        return SettingsStore.inDataDirectoryOf(paths).loadCardSetup();
    }

    /**
     * Saves the card's settings and applies them. Writes a file: never call it on the JavaFX
     * Application Thread.
     *
     * @param setup whether the card is on, and where it goes
     */
    public void applyCardSetup(CardSetup setup) {
        SettingsStore.inDataDirectoryOf(paths).saveCardSetup(setup);
        configureCard(setup);
    }

    /**
     * Draws the card as it would look now, into a file in the system's temporary folder, without
     * publishing it ("Open preview"). Reads the history: never call it on the JavaFX Application
     * Thread.
     *
     * @return the SVG file
     * @throws IOException if the file can't be written
     */
    public Path renderCardPreview() throws IOException {
        Path preview = Path.of(System.getProperty("java.io.tmpdir"), "sonorune-card-preview.svg");
        Files.writeString(preview, cardRenderer.render(cardBuilder.execute()));
        return preview;
    }

    /**
     * Applies the card's settings, on the card's own thread.
     *
     * @param setup whether the card is on, and where it goes
     */
    public void configureCard(CardSetup setup) {
        Objects.requireNonNull(setup, "setup must not be null");
        cardScheduler.execute(() -> onCardThread(() -> card.configure(setup)));
    }

    /** Publishes the card now, skipping the 10-minute wait ("Publish now"). */
    public void publishCardNow() {
        cardScheduler.execute(() -> onCardThread(card::publishNow));
    }

    /**
     * Saves the card's token in the system's secure storage (ADR 0017) and tells the card. Blocks
     * briefly: never call it on the JavaFX Application Thread.
     *
     * @param token the token
     * @throws com.sonorune.core.ports.CardTokenStoreException if it can't be saved
     */
    public void saveCardToken(CardToken token) {
        cardTokens.save(token);
        cardScheduler.execute(() -> onCardThread(card::tokenChanged));
    }

    /**
     * Removes the card's token from the system's secure storage and tells the card. Blocks briefly:
     * never call it on the JavaFX Application Thread.
     *
     * @throws com.sonorune.core.ports.CardTokenStoreException if it can't be removed
     */
    public void removeCardToken() {
        cardTokens.remove();
        cardScheduler.execute(() -> onCardThread(card::tokenChanged));
    }

    /**
     * Tells whether a token is saved, without revealing it. Blocks briefly: never call it on the
     * JavaFX Application Thread.
     *
     * @return true if a valid token is saved
     * @throws com.sonorune.core.ports.CardTokenStoreException if the storage can't be read
     */
    public boolean hasCardToken() {
        return cardTokens.load().isPresent();
    }

    /**
     * Registers a listener for the card's status, called on the card's thread.
     *
     * @param listener the listener
     */
    public void addCardStatusListener(Consumer<CardStatus> listener) {
        card.addStatusListener(listener);
    }

    private static void onCardThread(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            // A scheduled task that throws is never run again: log and keep the card alive.
            LOG.error("The GitHub card failed unexpectedly", e);
        }
    }

    /** A cached cover's bytes, for the card; never downloads. */
    private Optional<byte[]> cachedCoverBytes(URI url) {
        return artwork.cachedArtworkFor(url)
                .flatMap(
                        file -> {
                            try {
                                return Optional.of(Files.readAllBytes(file));
                            } catch (IOException e) {
                                LOG.warn("Couldn't read a cached cover for the card", e);
                                return Optional.empty();
                            }
                        });
    }

    /** The logo for the card, from the app's resources (ADR 0011). */
    private static Optional<byte[]> readLogo() {
        try (InputStream in = AppServices.class.getResourceAsStream("/images/logo.png")) {
            return in == null ? Optional.empty() : Optional.of(in.readAllBytes());
        } catch (IOException e) {
            LOG.warn("Couldn't read the logo for the GitHub card", e);
            return Optional.empty();
        }
    }

    /**
     * Turns a problem with the listening history into a message for the window (ADR 0016).
     *
     * @param status the history's status
     * @return what to show instead of the list, or empty if the history is fine
     */
    public static Optional<String> describeDatabaseProblem(DatabaseStatus status) {
        return switch (status.state()) {
            case READY -> Optional.empty();
            case DAMAGED ->
                    Optional.of(
                            "Your listening history file is damaged, so Sonorune can't show it or"
                                    + " add to it. New plays are kept safe in the meantime. To fix"
                                    + " it, quit Sonorune, then in its data folder (the folder"
                                    + " that holds the logs folder) replace sonorune.db with a"
                                    + " copy from the backups folder, or move sonorune.db away to"
                                    + " start a new history. Settings → Open log folder has the"
                                    + " details.");
            case UNAVAILABLE ->
                    Optional.of(
                            "Sonorune can't open your listening history right now; another"
                                    + " program may be using it. New plays are kept safe and are"
                                    + " added automatically once it's available again.");
        };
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
