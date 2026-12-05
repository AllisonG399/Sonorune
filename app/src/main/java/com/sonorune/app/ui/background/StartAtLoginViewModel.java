package com.sonorune.app.ui.background;

import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.infrastructure.startup.StartAtLogin;
import com.sonorune.infrastructure.startup.StartAtLogin.Status;
import com.sonorune.infrastructure.startup.StartAtLoginException;
import java.util.Objects;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

/**
 * The "Start Sonorune when I sign in to Windows" setting (ADR 0018). Off by default, and offered
 * only by the installed app on Windows.
 *
 * <p>The registry is the only record of the setting, so it is read when Settings loads and after
 * every change: a change made in Windows' own Startup apps settings shows here too. Reading and
 * changing run in the background. Methods and property changes happen on the JavaFX Application
 * Thread.
 */
public final class StartAtLoginViewModel {

    static final String AVAILABLE_NOTE =
            "With \"Keep recording when the window is closed\" on, Sonorune starts quietly in the"
                    + " system tray. Otherwise its window opens.";
    static final String OFF_IN_WINDOWS_NOTE =
            "Turned off in Windows' Startup apps settings. Check the box to turn it back on.";
    static final String NOT_INSTALLED_NOTE = "Available in the installed Sonorune.";
    static final String NOT_WINDOWS_NOTE = "Available on Windows only.";
    static final String UNREADABLE_NOTE =
            "Couldn't read this setting from Windows. The log has the details.";

    private final StartAtLogin setting;
    private final BackgroundRunner worker;

    private final ReadOnlyBooleanWrapper enabled = new ReadOnlyBooleanWrapper(false);
    private final ReadOnlyBooleanWrapper available = new ReadOnlyBooleanWrapper(false);
    private final ReadOnlyStringWrapper note = new ReadOnlyStringWrapper("");
    private Status shown = Status.OFF;
    private boolean showing;

    /**
     * Creates the view model; nothing is shown until {@link #load()}.
     *
     * @param setting the setting in Windows
     * @param worker runs the registry work off the JavaFX thread, in order
     * @throws NullPointerException if an argument is null
     */
    public StartAtLoginViewModel(StartAtLogin setting, BackgroundRunner worker) {
        this.setting = Objects.requireNonNull(setting, "setting must not be null");
        this.worker = Objects.requireNonNull(worker, "worker must not be null");
        enabled.addListener(
                (observable, was, is) -> {
                    if (!showing) {
                        change(is);
                    }
                });
    }

    /** Reads the setting from Windows and shows it. */
    public void load() {
        worker.run(
                "Reading the start-at-login setting",
                setting::status,
                this::show,
                failure -> {
                    available.set(false);
                    note.set(UNREADABLE_NOTE);
                });
    }

    /**
     * The user checked or unchecked the box; changed in Windows in the background.
     *
     * @param value whether Sonorune should start when the user signs in
     */
    public void setEnabled(boolean value) {
        enabled.set(value);
    }

    /** Whether Sonorune starts at sign-in; shown by the checkbox. */
    public ReadOnlyBooleanProperty enabledProperty() {
        return enabled.getReadOnlyProperty();
    }

    /** Whether the setting can be changed here. */
    public ReadOnlyBooleanProperty availableProperty() {
        return available.getReadOnlyProperty();
    }

    /** A short explanation under the checkbox, or what went wrong. */
    public ReadOnlyStringProperty noteProperty() {
        return note.getReadOnlyProperty();
    }

    private void change(boolean value) {
        Status before = shown;
        worker.run(
                value ? "Turning on start at login" : "Turning off start at login",
                () -> {
                    setting.setEnabled(value);
                    return setting.status();
                },
                this::show,
                failure -> {
                    show(before); // the checkbox goes back to what Windows has
                    note.set(
                            (failure instanceof StartAtLoginException
                                            ? failure.getMessage() + "."
                                            : "Couldn't change this setting.")
                                    + " Nothing was changed; the log has the details.");
                });
    }

    private void show(Status status) {
        shown = status;
        showing = true;
        try {
            enabled.set(status == Status.ON);
        } finally {
            showing = false;
        }
        available.set(status.isAvailable());
        note.set(
                switch (status) {
                    case ON, OFF -> AVAILABLE_NOTE;
                    case OFF_IN_WINDOWS -> OFF_IN_WINDOWS_NOTE;
                    case NOT_INSTALLED -> NOT_INSTALLED_NOTE;
                    case NOT_WINDOWS -> NOT_WINDOWS_NOTE;
                });
    }
}
