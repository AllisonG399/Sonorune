package com.sonorune.app.ui.webhook;

import java.util.Objects;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;

/**
 * Controller for {@code webhook-url.fxml}. Thin, as CLAUDE.md requires: it binds controls to the
 * {@link WebhookUrlViewModel} and forwards the Copy click; the view model holds all state.
 */
public final class WebhookUrlController {

    private static final PseudoClass ERROR = PseudoClass.getPseudoClass("error");

    private final WebhookUrlViewModel viewModel;

    @FXML private TextField urlField;
    @FXML private Button copyButton;
    @FXML private Label statusLabel;

    /**
     * Creates the controller. Called by the FXML loader's controller factory.
     *
     * @param viewModel the state to show
     */
    public WebhookUrlController(WebhookUrlViewModel viewModel) {
        this.viewModel = Objects.requireNonNull(viewModel, "view model must not be null");
    }

    /** Called by the FXML loader once the controls exist. */
    @FXML
    void initialize() {
        urlField.textProperty().bind(viewModel.urlProperty());
        statusLabel.textProperty().bind(viewModel.statusProperty());
        copyButton.disableProperty().bind(viewModel.copyDisabledProperty());
        viewModel
                .failedProperty()
                .addListener(
                        (observable, wasFailed, isFailed) ->
                                statusLabel.pseudoClassStateChanged(ERROR, isFailed));
    }

    @FXML
    void onCopy() {
        ClipboardContent content = new ClipboardContent();
        content.putString(viewModel.copy());
        Clipboard.getSystemClipboard().setContent(content);
    }
}
