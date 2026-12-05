package com.sonorune.app.ui.background;

import java.util.Objects;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;

/**
 * Controller for {@code start-at-login.fxml}: the "Start Sonorune when I sign in to Windows"
 * checkbox. Thin: it binds the checkbox to the {@link StartAtLoginViewModel}.
 */
public final class StartAtLoginController {

    private final StartAtLoginViewModel viewModel;

    @FXML private CheckBox startAtLogin;
    @FXML private Label note;

    /**
     * Creates the controller. Called by the FXML loader's controller factory.
     *
     * @param viewModel the setting to show
     */
    public StartAtLoginController(StartAtLoginViewModel viewModel) {
        this.viewModel = Objects.requireNonNull(viewModel, "view model must not be null");
    }

    /** Called by the FXML loader once the controls exist. */
    @FXML
    void initialize() {
        startAtLogin.setSelected(viewModel.enabledProperty().get());
        viewModel
                .enabledProperty()
                .addListener((observable, was, is) -> startAtLogin.setSelected(is));
        startAtLogin
                .selectedProperty()
                .addListener((observable, was, is) -> viewModel.setEnabled(is));
        startAtLogin.disableProperty().bind(viewModel.availableProperty().not());
        note.textProperty().bind(viewModel.noteProperty());
    }
}
