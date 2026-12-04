package com.sonorune.app.ui.background;

import com.sonorune.app.ui.background.CloseNotice.Answer;
import com.sonorune.app.ui.background.CloseNotice.Decision;
import java.util.Optional;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.stage.Stage;

/** Controller for {@code close-notice.fxml}: records the choice and closes the notice. */
public final class CloseNoticeController {

    static final String KEEP_TEXT =
            "Songs you play while Sonorune is closed can't be added later. Keep it running in the"
                    + " background to keep recording; it stays in the system tray.";
    static final String QUIT_ONLY_TEXT =
            "Songs you play while Sonorune is closed can't be added later.";

    private final boolean canKeepRecording;
    private Answer answer;

    @FXML private Label body;
    @FXML private CheckBox dontRemind;
    @FXML private Button keepButton;
    @FXML private Button quitButton;

    CloseNoticeController(boolean canKeepRecording) {
        this.canKeepRecording = canKeepRecording;
    }

    @FXML
    void initialize() {
        body.setText(canKeepRecording ? KEEP_TEXT : QUIT_ONLY_TEXT);
        keepButton.setVisible(canKeepRecording);
        keepButton.setManaged(canKeepRecording);
        keepButton.setDefaultButton(canKeepRecording);
        quitButton.setDefaultButton(!canKeepRecording);
        // Escape closes the notice without an answer: the window stays open.
        body.sceneProperty()
                .addListener(
                        (observable, oldScene, scene) -> {
                            if (scene != null) {
                                scene.setOnKeyPressed(
                                        event -> {
                                            if (event.getCode() == KeyCode.ESCAPE) {
                                                close();
                                            }
                                        });
                            }
                        });
    }

    @FXML
    void onKeepRecording() {
        answer = new Answer(Decision.KEEP_RECORDING, dontRemind.isSelected());
        close();
    }

    @FXML
    void onQuit() {
        answer = new Answer(Decision.QUIT, dontRemind.isSelected());
        close();
    }

    Optional<Answer> answer() {
        return Optional.ofNullable(answer);
    }

    private void close() {
        ((Stage) body.getScene().getWindow()).close();
    }
}
