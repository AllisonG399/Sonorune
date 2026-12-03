package com.sonorune.app;

import com.sonorune.app.config.AppServices;
import com.sonorune.app.ui.webhook.WebhookUrlController;
import com.sonorune.app.ui.webhook.WebhookUrlViewModel;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.util.Objects;
import javafx.application.Application;
import javafx.concurrent.Task;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * JavaFX application lifecycle for Sonorune.
 *
 * <p>The window appears immediately; the slow startup work (settings, database, receiver) runs on a
 * background thread, and its result reaches the window through the view model on the JavaFX
 * Application Thread.
 */
public final class SonoruneApplication extends Application {

    private static final Logger LOG = LoggerFactory.getLogger(SonoruneApplication.class);
    private static final String TITLE = "Sonorune";
    private static final double INITIAL_WIDTH = 480;
    private static final double INITIAL_HEIGHT = 640;

    private final AppServices services = AppServices.forCurrentSystem();
    private final WebhookUrlViewModel webhookUrl = new WebhookUrlViewModel();

    @Override
    public void start(Stage stage) throws IOException {
        FXMLLoader loader = new FXMLLoader(resource("/fxml/main-view.fxml"));
        loader.setControllerFactory(this::createController);
        Parent root = loader.load();
        Scene scene = new Scene(root, INITIAL_WIDTH, INITIAL_HEIGHT);
        scene.getStylesheets().add(resource("/styles/app.css").toExternalForm());

        stage.setTitle(TITLE);
        stage.setScene(scene);
        stage.show();

        startServicesInBackground();
    }

    /** Called by JavaFX when the last window closes. */
    @Override
    public void stop() {
        services.close();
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
        startup.setOnSucceeded(event -> webhookUrl.showUrl(startup.getValue()));
        startup.setOnFailed(
                event -> {
                    Throwable failure = startup.getException();
                    LOG.error("Startup failed", failure);
                    webhookUrl.showError(AppServices.describeStartupFailure(failure));
                });

        Thread thread = new Thread(startup, "sonorune-startup");
        thread.setDaemon(true);
        thread.start();
    }

    /** Builds controllers with their dependencies; FXML only names the controller class. */
    private Object createController(Class<?> type) {
        if (type == WebhookUrlController.class) {
            return new WebhookUrlController(webhookUrl);
        }
        throw new IllegalArgumentException("No controller registered for " + type.getName());
    }

    private static URL resource(String path) {
        return Objects.requireNonNull(
                SonoruneApplication.class.getResource(path), () -> "Missing resource: " + path);
    }
}
