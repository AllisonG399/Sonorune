package com.sonorune.app.ui.errors;

import java.util.Objects;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;

/** Controller for {@code error-banner.fxml}. Thin: binds the banner to its view model. */
public final class ErrorBannerController {

    private final ErrorBannerViewModel viewModel;

    @FXML private HBox banner;
    @FXML private Label message;

    /**
     * Creates the controller. Called by the FXML loader's controller factory.
     *
     * @param viewModel the banner's state
     */
    public ErrorBannerController(ErrorBannerViewModel viewModel) {
        this.viewModel = Objects.requireNonNull(viewModel, "view model must not be null");
    }

    /** Called by the FXML loader once the controls exist. */
    @FXML
    void initialize() {
        message.setText(ErrorBannerViewModel.MESSAGE);
        banner.visibleProperty().bind(viewModel.visibleProperty());
        banner.managedProperty().bind(viewModel.visibleProperty());
    }

    @FXML
    void onDismiss() {
        viewModel.dismiss();
    }
}
