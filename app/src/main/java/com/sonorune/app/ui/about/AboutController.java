package com.sonorune.app.ui.about;

import java.util.Objects;
import java.util.Optional;
import javafx.fxml.FXML;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;

/**
 * Controller for {@code about.fxml}: shows "Sonorune 0.1.0 · MIT license" and, in the installed
 * app, a link to the third-party notices.
 */
public final class AboutController {

    private final String version;
    private final Optional<Runnable> openNotices;

    @FXML private Label versionLine;
    @FXML private Hyperlink noticesLink;

    /**
     * Creates the controller. Called by the FXML loader's controller factory.
     *
     * @param version Sonorune's version
     * @param openNotices opens the third-party notices, or empty to hide the link (from source)
     */
    public AboutController(String version, Optional<Runnable> openNotices) {
        this.version = Objects.requireNonNull(version, "version must not be null");
        this.openNotices = Objects.requireNonNull(openNotices, "action must not be null");
    }

    /** Called by the FXML loader once the controls exist. */
    @FXML
    void initialize() {
        versionLine.setText("Sonorune " + version + " · MIT license");
        noticesLink.setVisible(openNotices.isPresent());
        noticesLink.setManaged(openNotices.isPresent());
    }

    @FXML
    void onOpenNotices() {
        openNotices.ifPresent(Runnable::run);
    }
}
