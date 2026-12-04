package com.sonorune.app.ui.webhook;

import java.net.URI;
import java.util.Objects;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

/**
 * The state of the "Settings" section of the main window (ADR 0008, ADR 0011): the Web Scrobbler
 * URL to paste into Web Scrobbler, a status line, whether copying is possible, and whether the
 * section is open. The section also holds the background setting (ADR 0012), which has its own view
 * model.
 *
 * <p>The section starts closed. It opens by itself when the receiver can't start and, through
 * {@link #open()}, on first start, when there is no history yet. It never closes by itself, so the
 * window doesn't jump around while someone is using it; only the user closes it.
 *
 * <p>MVVM: the controller binds its controls to these read-only properties and never decides
 * anything itself. Updates must happen on the JavaFX Application Thread, like any property bound to
 * a control.
 */
public final class WebhookUrlViewModel {

    static final String STARTING = "Starting the Web Scrobbler receiver…";
    static final String READY =
            "Paste this URL into Web Scrobbler's webhook settings. It contains a secret: don't"
                    + " share it.";
    static final String COPIED = "Copied. Paste it into Web Scrobbler's webhook settings.";

    private final ReadOnlyStringWrapper url = new ReadOnlyStringWrapper("");
    private final ReadOnlyStringWrapper status = new ReadOnlyStringWrapper(STARTING);
    private final ReadOnlyBooleanWrapper copyDisabled = new ReadOnlyBooleanWrapper(true);
    private final ReadOnlyBooleanWrapper failed = new ReadOnlyBooleanWrapper(false);
    private final ReadOnlyBooleanWrapper expanded = new ReadOnlyBooleanWrapper(false);

    /**
     * Shows the receiver's URL, ready to copy.
     *
     * @param webhookUrl the URL with the secret token
     */
    public void showUrl(URI webhookUrl) {
        url.set(Objects.requireNonNull(webhookUrl, "webhook url must not be null").toString());
        status.set(READY);
        copyDisabled.set(false);
        failed.set(false);
    }

    /**
     * Shows that the receiver couldn't start.
     *
     * @param message what went wrong and what to do; must not contain the token
     */
    public void showError(String message) {
        url.set("");
        status.set(Objects.requireNonNull(message, "message must not be null"));
        copyDisabled.set(true);
        failed.set(true);
        expanded.set(true); // a problem needs to be seen
    }

    /** Opens the section, for example on first start, when the URL still has to be set up. */
    public void open() {
        expanded.set(true);
    }

    /** Opens the section if it is closed, and closes it if it is open: the user's click. */
    public void toggle() {
        expanded.set(!expanded.get());
    }

    /**
     * Returns the text to put on the clipboard and confirms the copy in the status line.
     *
     * @return the webhook URL
     * @throws IllegalStateException if there is no URL to copy
     */
    public String copy() {
        if (copyDisabled.get()) {
            throw new IllegalStateException("there is no webhook URL to copy");
        }
        status.set(COPIED);
        return url.get();
    }

    /** The webhook URL, or empty while starting or after a failure. */
    public ReadOnlyStringProperty urlProperty() {
        return url.getReadOnlyProperty();
    }

    /** A short explanation of the current state. */
    public ReadOnlyStringProperty statusProperty() {
        return status.getReadOnlyProperty();
    }

    /** Whether the Copy button should be disabled. */
    public ReadOnlyBooleanProperty copyDisabledProperty() {
        return copyDisabled.getReadOnlyProperty();
    }

    /** Whether the section is open, showing the URL and status. */
    public ReadOnlyBooleanProperty expandedProperty() {
        return expanded.getReadOnlyProperty();
    }

    /** Whether the receiver failed to start, for styling the status as an error. */
    public ReadOnlyBooleanProperty failedProperty() {
        return failed.getReadOnlyProperty();
    }
}
