package com.sonorune.app.ui.logs;

import java.util.Objects;
import javafx.fxml.FXML;

/**
 * Controller for {@code log-folder.fxml}: the "Open log folder" link. Thin: opening the folder (off
 * the JavaFX thread, creating it if needed) is the caller's job.
 */
public final class LogFolderController {

    private final Runnable openLogFolder;

    /**
     * Creates the controller. Called by the FXML loader's controller factory.
     *
     * @param openLogFolder opens the log folder in the system's file manager
     */
    public LogFolderController(Runnable openLogFolder) {
        this.openLogFolder = Objects.requireNonNull(openLogFolder, "action must not be null");
    }

    @FXML
    void onOpen() {
        openLogFolder.run();
    }
}
