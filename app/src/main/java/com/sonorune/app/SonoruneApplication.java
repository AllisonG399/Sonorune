package com.sonorune.app;

import com.sonorune.app.config.AppServices;
import com.sonorune.app.config.AppVersion;
import com.sonorune.app.config.ThirdPartyNotices;
import com.sonorune.app.ui.about.AboutController;
import com.sonorune.app.ui.background.BackgroundController;
import com.sonorune.app.ui.background.BackgroundViewModel;
import com.sonorune.app.ui.background.CloseNotice;
import com.sonorune.app.ui.background.StartAtLoginController;
import com.sonorune.app.ui.background.StartAtLoginViewModel;
import com.sonorune.app.ui.background.SystemTrayIcon;
import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.app.ui.common.HeaderController;
import com.sonorune.app.ui.common.ImageLoading;
import com.sonorune.app.ui.common.Logo;
import com.sonorune.app.ui.common.RefreshOnNewPlay;
import com.sonorune.app.ui.errors.ErrorBannerController;
import com.sonorune.app.ui.errors.ErrorBannerViewModel;
import com.sonorune.app.ui.errors.UncaughtErrorHandler;
import com.sonorune.app.ui.githubcard.GitHubCardActions;
import com.sonorune.app.ui.githubcard.GitHubCardController;
import com.sonorune.app.ui.githubcard.GitHubCardViewModel;
import com.sonorune.app.ui.logs.LogFolderController;
import com.sonorune.app.ui.recentlyplayed.NowPlayingController;
import com.sonorune.app.ui.recentlyplayed.NowPlayingViewModel;
import com.sonorune.app.ui.recentlyplayed.RecentlyPlayedController;
import com.sonorune.app.ui.recentlyplayed.RecentlyPlayedViewModel;
import com.sonorune.app.ui.recentlyplayed.RelativeTimeFormatter;
import com.sonorune.app.ui.webhook.WebhookUrlController;
import com.sonorune.app.ui.webhook.WebhookUrlViewModel;
import com.sonorune.core.domain.model.CardSetup;
import com.sonorune.core.domain.model.CardToken;
import com.sonorune.core.ports.CardTokenStoreException;
import com.sonorune.infrastructure.filesystem.BackgroundSettings;
import com.sonorune.infrastructure.filesystem.SingleInstance;
import com.sonorune.infrastructure.startup.StartAtLogin;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * JavaFX application lifecycle for Sonorune.
 *
 * <p>The window appears immediately; the slow startup work (settings, database, receiver) runs on a
 * background thread, and its result reaches the window through the view models on the JavaFX
 * Application Thread. The list of recent plays is loaded once startup has brought the database up
 * to date, and again whenever a new play is saved.
 *
 * <p>Closing the window doesn't simply quit (ADR 0012): with "Keep recording when the window is
 * closed" on, the window hides and Sonorune stays in the system tray; otherwise a notice first
 * warns that recording stops. So JavaFX's automatic exit is off, and Sonorune quits explicitly.
 *
 * <p>Started by Windows at sign-in (ADR 0018), the window waits for the background settings: with
 * "Keep recording when the window is closed" on, Sonorune starts quietly in the system tray;
 * otherwise, or if the settings can't be read, the window opens as usual.
 */
public final class SonoruneApplication extends Application {

    private static final Logger LOG = LoggerFactory.getLogger(SonoruneApplication.class);
    private static final String TITLE = "Sonorune";
    private static final double INITIAL_WIDTH = 480;
    private static final double INITIAL_HEIGHT = 880;
    private static final double MIN_WIDTH = 400;
    private static final double MIN_HEIGHT = 560;
    private static final double ICON_SIZE = 256;
    private static final String STILL_RECORDING_TITLE = "Sonorune is still recording";
    private static final String STILL_RECORDING_TEXT =
            "It keeps running here in the system tray. Open it or quit from this icon.";

    private final AppServices services = AppServices.forCurrentSystem();
    // One thread each: history reads stay in order, and a slow cover never delays the list.
    private final ExecutorService historyWorker = singleDaemonThread("sonorune-history");
    private final ExecutorService coverWorker = singleDaemonThread("sonorune-covers");
    private final ExecutorService settingsWorker = singleDaemonThread("sonorune-settings");

    private final ErrorBannerViewModel errorBanner = new ErrorBannerViewModel();
    private final WebhookUrlViewModel webhookUrl = new WebhookUrlViewModel();
    private final RecentlyPlayedViewModel recentlyPlayed =
            new RecentlyPlayedViewModel(
                    services.recentPlays(),
                    services.artwork()::artworkFor,
                    BackgroundRunner.deliveringToFxThread(historyWorker),
                    BackgroundRunner.deliveringToFxThread(coverWorker),
                    new RelativeTimeFormatter(Clock.systemDefaultZone()));
    private final NowPlayingViewModel nowPlaying =
            new NowPlayingViewModel(
                    services.nowPlaying(),
                    recentlyPlayed.rows(),
                    services.artwork()::artworkFor,
                    BackgroundRunner.deliveringToFxThread(coverWorker));
    private final BackgroundViewModel background =
            new BackgroundViewModel(
                    services::saveBackgroundSettings,
                    BackgroundRunner.deliveringToFxThread(settingsWorker));
    // Starting at sign-in (ADR 0018): the registry is read and written on the settings worker.
    private final StartAtLoginViewModel startAtLogin =
            new StartAtLoginViewModel(
                    StartAtLogin.forCurrentSystem(),
                    BackgroundRunner.deliveringToFxThread(settingsWorker));
    // The GitHub card's settings (ADR 0007): blocking work on the settings worker.
    private final GitHubCardViewModel cardSettings =
            new GitHubCardViewModel(
                    new CardActions(),
                    BackgroundRunner.deliveringToFxThread(settingsWorker),
                    Clock.systemDefaultZone());
    // Tray clicks arrive on the AWT event thread: hand them to the JavaFX thread.
    private final SystemTrayIcon tray =
            new SystemTrayIcon(
                    () -> Platform.runLater(this::showWindow), () -> Platform.runLater(this::quit));

    // Set by Launcher before JavaFX starts the application; null when started another way (an IDE).
    private static volatile SingleInstance singleInstance;

    private Stage window;
    // Started by Windows at sign-in: the window waits until the settings say whether to open.
    private boolean startedAtLogin;
    // Set once shutting down has begun, by Quit or by the system (logoff, shutdown): only once.
    private final AtomicBoolean shuttingDown = new AtomicBoolean();

    /**
     * Hands over the single-instance lock that {@link Launcher} acquired, so this application can
     * answer a second launch by showing its window, and release the lock when it quits.
     *
     * @param instance the held lock, or null if there is none
     */
    static void useSingleInstance(SingleInstance instance) {
        singleInstance = instance;
    }

    @Override
    public void start(Stage stage) throws IOException {
        LOG.info(
                "Sonorune {} starting (Java {}, {} {})",
                AppVersion.current(),
                System.getProperty("java.version"),
                System.getProperty("os.name"),
                System.getProperty("os.version"));
        window = stage;
        startedAtLogin = getParameters().getRaw().contains(StartAtLogin.LOGIN_ARGUMENT);
        if (startedAtLogin) {
            LOG.info("Started by Windows at sign-in");
        }
        Platform.setImplicitExit(false); // hiding the window to the tray must not quit
        // The crash safety net, now with the banner: an error in the window is logged and shown.
        UncaughtErrorHandler errors =
                new UncaughtErrorHandler(
                        Platform::isFxApplicationThread, Platform::runLater, errorBanner::show);
        Thread.setDefaultUncaughtExceptionHandler(errors);
        Thread.currentThread().setUncaughtExceptionHandler(errors);
        // When Windows logs off or shuts down, the program ends without JavaFX's stop(): close
        // the receiver properly anyway, so a scrobble in progress still finishes (ADR 0012).
        Runtime.getRuntime()
                .addShutdownHook(new Thread(this::shutDownBySystem, "sonorune-shutdown"));
        FXMLLoader loader = new FXMLLoader(resource("/fxml/main-view.fxml"));
        loader.setControllerFactory(this::createController);
        Parent root = loader.load();
        // Never taller than the screen; the middle of the window scrolls when it is short.
        double height =
                Math.min(INITIAL_HEIGHT, Screen.getPrimary().getVisualBounds().getHeight() - 40);
        Scene scene = new Scene(root, INITIAL_WIDTH, height);
        // The tokens first: app.css refers to the colors theme.css defines.
        scene.getStylesheets()
                .addAll(
                        resource("/styles/theme.css").toExternalForm(),
                        resource("/styles/app.css").toExternalForm());

        stage.setTitle(TITLE);
        stage.setMinWidth(MIN_WIDTH);
        stage.setMinHeight(MIN_HEIGHT);
        Logo.load(ICON_SIZE)
                .ifPresent(logo -> ImageLoading.whenLoaded(logo, stage.getIcons()::add));
        stage.setScene(scene);
        stage.setOnCloseRequest(
                event -> {
                    event.consume(); // the decision is ours: hide, ask, or quit
                    onCloseRequested();
                });
        if (!startedAtLogin) {
            stage.show(); // at sign-in, the background settings decide (loadBackgroundSettings)
        }

        // Live updates (Observer): each new play reloads the list; the now-playing panel follows
        // the list's first row on its next refresh.
        services.addPlayListener(new RefreshOnNewPlay(Platform::runLater, recentlyPlayed::reload));
        // A damaged or unavailable history is explained in place of the list (ADR 0016).
        services.addDatabaseStatusListener(
                status ->
                        Platform.runLater(
                                () ->
                                        AppServices.describeDatabaseProblem(status)
                                                .ifPresentOrElse(
                                                        recentlyPlayed::showDatabaseProblem,
                                                        recentlyPlayed::clearDatabaseProblem)));
        // First start: with no history yet, open the setup so the webhook URL is in view.
        recentlyPlayed
                .stateProperty()
                .addListener(
                        (observable, oldState, state) -> {
                            if (state == RecentlyPlayedViewModel.State.EMPTY) {
                                webhookUrl.open();
                            }
                        });
        background.runInBackgroundProperty().addListener((observable, was, is) -> updateTray());
        background.trayAvailableProperty().addListener((observable, was, is) -> updateTray());
        loadBackgroundSettings();
        startAtLogin.load();
        services.addCardStatusListener(
                status -> Platform.runLater(() -> cardSettings.statusChanged(status)));
        loadCardSettings();
        SingleInstance instance = singleInstance;
        if (instance != null) {
            // A second launch asks for the window: bring it back, even from the tray.
            instance.onShowRequested(() -> Platform.runLater(this::showWindow));
        }
        startServicesInBackground();
    }

    /** Called by JavaFX after {@link Platform#exit()}. */
    @Override
    public void stop() {
        if (!shuttingDown.compareAndSet(false, true)) {
            return;
        }
        services.close();
        SingleInstance instance = singleInstance;
        if (instance != null) {
            instance.close(); // after the receiver: a new Sonorune may start now
        }
        historyWorker.shutdownNow();
        coverWorker.shutdownNow();
        // Let a last settings save (for example "Don't remind me again") finish.
        settingsWorker.shutdown();
        try {
            if (!settingsWorker.awaitTermination(2, TimeUnit.SECONDS)) {
                LOG.warn("Saving the settings didn't finish within 2 seconds");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Runs when the program ends for any reason; does the essentials unless stop() already ran. */
    private void shutDownBySystem() {
        if (!shuttingDown.compareAndSet(false, true)) {
            return; // a normal quit: stop() has done everything
        }
        LOG.info("Sonorune is being closed by the system (for example, Windows is logging off)");
        services.close(); // lets a scrobble in progress finish, then stops
        SingleInstance instance = singleInstance;
        if (instance != null) {
            instance.close();
        }
    }

    private void onCloseRequested() {
        switch (background.closeRequested()) {
            case HIDE -> hideToTray();
            case QUIT -> quit();
            case ASK ->
                    CloseNotice.ask(
                                    window,
                                    background.trayAvailableProperty().get(),
                                    window.getScene().getStylesheets())
                            .ifPresent(this::closeNoticeAnswered);
        }
    }

    private void closeNoticeAnswered(CloseNotice.Answer answer) {
        if (answer.decision() == CloseNotice.Decision.KEEP_RECORDING) {
            background.keepRecordingChosen(answer.dontRemindAgain());
            hideToTray();
        } else {
            background.quitChosen(answer.dontRemindAgain());
            quit();
        }
    }

    private void hideToTray() {
        tray.show(); // already there in the normal case; makes sure the way back exists
        window.hide();
        if (background.takeTrayHint()) {
            tray.notify(STILL_RECORDING_TITLE, STILL_RECORDING_TEXT);
        }
    }

    private void showWindow() {
        window.show();
        window.setIconified(false);
        window.toFront();
    }

    private void quit() {
        try {
            tray.hideAndWait(); // a tray icon left behind would keep the program running
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        Platform.exit();
    }

    /** Opens the log folder in the system's file manager, creating it first if needed. */
    private void openLogFolder() {
        Path logs = services.logDirectory();
        BackgroundRunner.deliveringToFxThread(settingsWorker)
                .run(
                        "Opening the log folder",
                        () -> Files.createDirectories(logs).toUri().toString(),
                        getHostServices()::showDocument,
                        failure -> {
                            // Already logged; nothing else to show.
                        });
    }

    /** Opens the third-party notices that ship with the installed app (ADR 0018). */
    private void openNotices(Path file) {
        BackgroundRunner.deliveringToFxThread(settingsWorker)
                .run(
                        "Opening the third-party notices",
                        () -> {
                            if (!Files.isRegularFile(file)) {
                                throw new IOException(
                                        "The third-party notices are missing: " + file);
                            }
                            return file.toUri().toString();
                        },
                        getHostServices()::showDocument,
                        failure -> {
                            // Already logged; nothing else to show.
                        });
    }

    private void updateTray() {
        if (background.isRunningInBackground()) {
            tray.show();
        } else if (background.trayAvailableProperty().get()) {
            tray.hide();
        }
    }

    /** Reads the background settings and checks for a system tray, both off the JavaFX thread. */
    private void loadBackgroundSettings() {
        BackgroundRunner.deliveringToFxThread(settingsWorker)
                .run(
                        "Loading the background settings",
                        () ->
                                new LoadedBackground(
                                        services.loadBackgroundSettings(),
                                        SystemTrayIcon.isSupported()),
                        loaded -> {
                            background.loaded(loaded.settings(), loaded.trayAvailable());
                            if (startedAtLogin && background.showWindowAtStart(true)) {
                                showWindow(); // not running in the background: open as usual
                            }
                        },
                        failure -> {
                            // Already logged; the defaults stay: off, and closing asks first.
                            if (startedAtLogin) {
                                showWindow(); // never leave Sonorune running out of sight
                            }
                        });
    }

    private record LoadedBackground(BackgroundSettings settings, boolean trayAvailable) {}

    /** Reads the card's settings and whether a token is saved, both off the JavaFX thread. */
    private void loadCardSettings() {
        BackgroundRunner.deliveringToFxThread(settingsWorker)
                .run(
                        "Loading the GitHub card settings",
                        () -> {
                            CardSetup setup = services.loadCardSetup();
                            services.configureCard(setup);
                            try {
                                return new LoadedCard(setup, services.hasCardToken(), null);
                            } catch (CardTokenStoreException e) {
                                return new LoadedCard(setup, false, e.getMessage() + ".");
                            }
                        },
                        loaded -> {
                            cardSettings.loaded(loaded.setup(), loaded.hasToken());
                            if (loaded.tokenProblem() != null) {
                                cardSettings.tokenUnreadable(loaded.tokenProblem());
                            }
                        },
                        failure -> {
                            // Already logged; the card stays off.
                        });
    }

    private record LoadedCard(CardSetup setup, boolean hasToken, String tokenProblem) {}

    /** The card's settings' actions, backed by the services and the system's browser. */
    private final class CardActions implements GitHubCardActions {

        @Override
        public void apply(CardSetup setup) {
            services.applyCardSetup(setup);
        }

        @Override
        public void saveToken(CardToken token) {
            services.saveCardToken(token);
        }

        @Override
        public void removeToken() {
            services.removeCardToken();
        }

        @Override
        public void publishNow() {
            services.publishCardNow();
        }

        @Override
        public Path renderPreview() throws IOException {
            return services.renderCardPreview();
        }

        @Override
        public void open(URI uri) {
            getHostServices().showDocument(uri.toString());
        }
    }

    private void startServicesInBackground() {
        Task<URI> startup =
                new Task<>() {
                    @Override
                    protected URI call() throws IOException {
                        return services.start();
                    }
                };
        // A Task's succeeded/failed handlers run on the JavaFX Application Thread.
        startup.setOnSucceeded(
                event -> {
                    webhookUrl.showUrl(startup.getValue());
                    recentlyPlayed.reload();
                });
        startup.setOnFailed(
                event -> {
                    Throwable failure = startup.getException();
                    LOG.error("Startup failed", failure);
                    webhookUrl.showError(AppServices.describeStartupFailure(failure));
                    // The history may still be readable (for example when only the port is
                    // taken); if it isn't, the list shows its own error.
                    recentlyPlayed.reload();
                });

        Thread thread = new Thread(startup, "sonorune-startup");
        thread.setDaemon(true);
        thread.start();
    }

    /** Builds controllers with their dependencies; FXML only names the controller class. */
    private Object createController(Class<?> type) {
        if (type == ErrorBannerController.class) {
            return new ErrorBannerController(errorBanner);
        }
        if (type == HeaderController.class) {
            return new HeaderController();
        }
        if (type == NowPlayingController.class) {
            return new NowPlayingController(nowPlaying);
        }
        if (type == RecentlyPlayedController.class) {
            return new RecentlyPlayedController(recentlyPlayed);
        }
        if (type == WebhookUrlController.class) {
            return new WebhookUrlController(webhookUrl);
        }
        if (type == BackgroundController.class) {
            return new BackgroundController(background);
        }
        if (type == StartAtLoginController.class) {
            return new StartAtLoginController(startAtLogin);
        }
        if (type == AboutController.class) {
            return new AboutController(
                    AppVersion.current(),
                    ThirdPartyNotices.expected().map(file -> () -> openNotices(file)));
        }
        if (type == GitHubCardController.class) {
            return new GitHubCardController(cardSettings);
        }
        if (type == LogFolderController.class) {
            return new LogFolderController(this::openLogFolder);
        }
        throw new IllegalArgumentException("No controller registered for " + type.getName());
    }

    private static ExecutorService singleDaemonThread(String name) {
        // Daemon threads never keep the app alive after the window closes.
        return Executors.newSingleThreadExecutor(Thread.ofPlatform().name(name).daemon().factory());
    }

    private static URL resource(String path) {
        return Objects.requireNonNull(
                SonoruneApplication.class.getResource(path), () -> "Missing resource: " + path);
    }
}
