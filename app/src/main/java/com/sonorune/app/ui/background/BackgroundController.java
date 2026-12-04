package com.sonorune.app.ui.background;

import java.util.Objects;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;

/**
 * Controller for {@code background.fxml}: the "Keep recording when the window is closed" checkbox.
 * Thin: it binds the checkbox to the {@link BackgroundViewModel}, which saves every change.
 */
public final class BackgroundController {

    private final BackgroundViewModel viewModel;

    @FXML private CheckBox runInBackground;
    @FXML private Label note;

    /**
     * Creates the controller. Called by the FXML loader's controller factory.
     *
     * @param viewModel the setting to show
     */
    public BackgroundController(BackgroundViewModel viewModel) {
        this.viewModel = Objects.requireNonNull(viewModel, "view model must not be null");
    }

    /** Called by the FXML loader once the controls exist. */
    @FXML
    void initialize() {
        // Two ways: the view model's value shows in the checkbox, and a click goes to the view
        // model, which saves it.
        runInBackground.setSelected(viewModel.runInBackgroundProperty().get());
        viewModel
                .runInBackgroundProperty()
                .addListener((observable, was, is) -> runInBackground.setSelected(is));
        runInBackground
                .selectedProperty()
                .addListener((observable, was, is) -> viewModel.setRunInBackground(is));
        runInBackground.disableProperty().bind(viewModel.trayAvailableProperty().not());
        note.textProperty().bind(viewModel.noteProperty());
    }
}
