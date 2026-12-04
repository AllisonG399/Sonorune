package com.sonorune.app;

import com.sonorune.app.config.AppServices;
import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.app.ui.common.HeaderController;
import com.sonorune.app.ui.common.ImageLoading;
import com.sonorune.app.ui.common.Logo;
import com.sonorune.app.ui.common.RefreshOnNewPlay;
import com.sonorune.app.ui.recentlyplayed.NowPlayingController;
import com.sonorune.app.ui.recentlyplayed.NowPlayingViewModel;
import com.sonorune.app.ui.recentlyplayed.RecentlyPlayedController;
import com.sonorune.app.ui.recentlyplayed.RecentlyPlayedViewModel;
import com.sonorune.app.ui.recentlyplayed.RelativeTimeFormatter;
import com.sonorune.app.ui.webhook.WebhookUrlController;
import com.sonorune.app.ui.webhook.WebhookUrlViewModel;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
 */
public final class SonoruneApplication extends Application {

    private static final Logger LOG = LoggerFactory.getLogger(SonoruneApplication.class);
    private static final String TITLE = "Sonorune";
    private static final double INITIAL_WIDTH = 480;
    private static final double INITIAL_HEIGHT = 880;
    private static final double MIN_WIDTH = 400;
    private static final double MIN_HEIGHT = 560;
    private static final double ICON_SIZE = 256;

    private final AppServices services = AppServices.forCurrentSystem();
    // One thread each: history reads stay in order, and a slow cover never delays the list.
    private final ExecutorService historyWorker = singleDaemonThread("sonorune-history");
    private final ExecutorService coverWorker = singleDaemonThread("sonorune-covers");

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

    @Override
    public void start(Stage stage) throws IOException {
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
        stage.show();

        // Live updates (Observer): each new play reloads the list; the now-playing panel follows
        // the list's first row on its next refresh.
        services.addPlayListener(new RefreshOnNewPlay(Platform::runLater, recentlyPlayed::reload));
        // First start: with no history yet, open the setup so the webhook URL is in view.
        recentlyPlayed
                .stateProperty()
                .addListener(
                        (observable, oldState, state) -> {
                            if (state == RecentlyPlayedViewModel.State.EMPTY) {
                                webhookUrl.open();
                            }
                        });
        startServicesInBackground();
    }

    /** Called by JavaFX when the last window closes. */
    @Override
    public void stop() {
        services.close();
        historyWorker.shutdownNow();
        coverWorker.shutdownNow();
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
