package com.sonorune.app.ui.webhook;

import java.util.Objects;
import javafx.beans.binding.Bindings;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.VBox;

/**
 * Controller for {@code webhook-url.fxml}. Thin, as CLAUDE.md requires: it binds controls to the
 * {@link WebhookUrlViewModel} and forwards the clicks; the view model holds all state.
 */
public final class WebhookUrlController {

    private static final PseudoClass ERROR = PseudoClass.getPseudoClass("error");

    private final WebhookUrlViewModel viewModel;

    static final String TITLE = "Web Scrobbler setup";

    @FXML private Button toggleButton;
    @FXML private VBox details;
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
        // ▸ closed, ▾ open: a text glyph, no icon library (ADR 0011).
        toggleButton
                .textProperty()
                .bind(
                        Bindings.when(viewModel.expandedProperty())
                                .then(TITLE + "  ▾")
                                .otherwise(TITLE + "  ▸"));
        toggleButton.setAccessibleText(TITLE);
        details.visibleProperty().bind(viewModel.expandedProperty());
        details.managedProperty().bind(viewModel.expandedProperty());
        viewModel
                .failedProperty()
                .addListener(
                        (observable, wasFailed, isFailed) ->
                                statusLabel.pseudoClassStateChanged(ERROR, isFailed));
    }

    @FXML
    void onToggle() {
        viewModel.toggle();
    }

    @FXML
    void onCopy() {
        ClipboardContent content = new ClipboardContent();
        content.putString(viewModel.copy());
        Clipboard.getSystemClipboard().setContent(content);
    }
}
