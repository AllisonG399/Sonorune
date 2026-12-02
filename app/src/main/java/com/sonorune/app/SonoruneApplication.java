package com.sonorune.app;

import java.io.IOException;
import java.net.URL;
import java.util.Objects;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

/** JavaFX application lifecycle for Sonorune. */
public final class SonoruneApplication extends Application {

    private static final String TITLE = "Sonorune";
    private static final double INITIAL_WIDTH = 480;
    private static final double INITIAL_HEIGHT = 640;

    @Override
    public void start(Stage stage) throws IOException {
        Parent root = FXMLLoader.load(resource("/fxml/main-view.fxml"));
        Scene scene = new Scene(root, INITIAL_WIDTH, INITIAL_HEIGHT);
        scene.getStylesheets().add(resource("/styles/app.css").toExternalForm());

        stage.setTitle(TITLE);
        stage.setScene(scene);
        stage.show();
    }

    private static URL resource(String path) {
        return Objects.requireNonNull(
                SonoruneApplication.class.getResource(path), () -> "Missing resource: " + path);
    }
}
