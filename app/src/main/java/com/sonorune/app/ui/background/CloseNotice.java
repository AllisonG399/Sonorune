package com.sonorune.app.ui.background;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * The notice shown when closing the window would stop recording (ADR 0012): "Keep recording in the
 * background" or "Quit", with "Don't remind me again". Closing the notice itself cancels, and the
 * window stays open.
 */
public final class CloseNotice {

    /** What the user decided. */
    public enum Decision {
        /** Keep Sonorune running in the system tray. */
        KEEP_RECORDING,
        /** Quit Sonorune. */
        QUIT
    }

    /**
     * The user's answer.
     *
     * @param decision keep recording or quit
     * @param dontRemindAgain whether "Don't remind me again" was checked
     */
    public record Answer(Decision decision, boolean dontRemindAgain) {

        /** Validates the answer. */
        public Answer {
            Objects.requireNonNull(decision, "decision must not be null");
        }
    }

    private CloseNotice() {}

    /**
     * Shows the notice and waits for the answer. Call on the JavaFX Application Thread.
     *
     * @param owner the main window, which the notice belongs to
     * @param canKeepRecording whether there is a system tray; without one, only "Quit" is offered
     * @param stylesheets the app's stylesheets, so the notice looks like the window
     * @return the answer, or empty if the notice was closed without one: then nothing happens
     */
    public static Optional<Answer> ask(
            Window owner, boolean canKeepRecording, List<String> stylesheets) {
        URL fxml =
                Objects.requireNonNull(
                        CloseNotice.class.getResource("/fxml/close-notice.fxml"),
                        "Missing resource: /fxml/close-notice.fxml");
        CloseNoticeController controller = new CloseNoticeController(canKeepRecording);
        FXMLLoader loader = new FXMLLoader(fxml);
        loader.setControllerFactory(type -> controller);
        Parent root;
        try {
            root = loader.load();
        } catch (IOException e) {
            throw new UncheckedIOException("could not load the close notice", e);
        }
        Scene scene = new Scene(root);
        scene.getStylesheets().addAll(stylesheets);

        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle("Close Sonorune?");
        stage.setResizable(false);
        if (owner instanceof Stage ownerStage) {
            stage.getIcons().setAll(ownerStage.getIcons());
        }
        stage.setScene(scene);
        stage.showAndWait();
        return controller.answer();
    }
}
