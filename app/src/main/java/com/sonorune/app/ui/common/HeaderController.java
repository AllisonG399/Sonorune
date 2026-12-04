package com.sonorune.app.ui.common;

import javafx.fxml.FXML;
import javafx.scene.image.ImageView;

/**
 * Controller for {@code header.fxml}: the logo mark next to the "Sonorune" wordmark (ADR 0011). The
 * mark takes no space until the logo file exists and has loaded.
 */
public final class HeaderController {

    /** The mark's displayed size, in pixels. */
    static final double LOGO_SIZE = 40;

    @FXML private ImageView logoView;

    /** Called by the FXML loader once the controls exist. */
    @FXML
    void initialize() {
        logoView.setVisible(false);
        logoView.setManaged(false);
        Logo.load(LOGO_SIZE * 2)
                .ifPresent(
                        image ->
                                ImageLoading.whenLoaded(
                                        image,
                                        loaded -> {
                                            logoView.setImage(loaded);
                                            logoView.setVisible(true);
                                            logoView.setManaged(true);
                                        }));
    }
}
