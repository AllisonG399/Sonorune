package com.sonorune.app.ui.about;

import java.util.Objects;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

/** Controller for {@code about.fxml}: shows "Sonorune 0.1.0 · MIT license". */
public final class AboutController {

    private final String version;

    @FXML private Label versionLine;

    /**
     * Creates the controller. Called by the FXML loader's controller factory.
     *
     * @param version Sonorune's version
     */
    public AboutController(String version) {
        this.version = Objects.requireNonNull(version, "version must not be null");
    }

    /** Called by the FXML loader once the controls exist. */
    @FXML
    void initialize() {
        versionLine.setText("Sonorune " + version + " · MIT license");
    }
}
