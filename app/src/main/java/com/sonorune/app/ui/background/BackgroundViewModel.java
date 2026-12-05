package com.sonorune.app.ui.background;

import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.infrastructure.filesystem.BackgroundSettings;
import java.util.Objects;
import java.util.function.Consumer;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

/**
 * Running in the background (ADR 0012): the "Keep recording when the window is closed" setting, and
 * what closing the window does.
 *
 * <p>Off by default. With it on (and a system tray available), closing the window hides it and
 * Sonorune keeps recording; the first time, a tray notification says so. With it off, closing first
 * warns that recording stops, unless the user chose "Don't remind me again".
 *
 * <p>Every change is saved in the background. Methods and property changes happen on the JavaFX
 * Application Thread.
 */
public final class BackgroundViewModel {

    /** What closing the window should do. */
    public enum CloseAction {
        /** Hide the window and keep recording; Sonorune stays in the system tray. */
        HIDE,
        /** Show the notice that closing stops recording, and let the user choose. */
        ASK,
        /** Quit Sonorune. */
        QUIT
    }

    static final String AVAILABLE_NOTE =
            "Sonorune stays in the system tray and keeps recording. Quit it from the tray icon.";
    static final String UNAVAILABLE_NOTE = "Not available on this desktop: it has no system tray.";

    private final Consumer<BackgroundSettings> saver;
    private final BackgroundRunner settingsWriter;

    private final ReadOnlyBooleanWrapper runInBackground = new ReadOnlyBooleanWrapper(false);
    private final ReadOnlyBooleanWrapper trayAvailable = new ReadOnlyBooleanWrapper(false);
    private final ReadOnlyStringWrapper note = new ReadOnlyStringWrapper(UNAVAILABLE_NOTE);
    private BackgroundSettings settings = BackgroundSettings.DEFAULTS;
    private boolean loading;

    /**
     * Creates the view model with the default settings (off, reminder on) and no tray, until {@link
     * #loaded} reports the saved settings.
     *
     * @param saver writes the settings to disk; may block. In the app, the settings file.
     * @param settingsWriter runs the saving off the JavaFX thread; a single-thread worker keeps the
     *     saves in order
     * @throws NullPointerException if an argument is null
     */
    public BackgroundViewModel(
            Consumer<BackgroundSettings> saver, BackgroundRunner settingsWriter) {
        this.saver = Objects.requireNonNull(saver, "saver must not be null");
        this.settingsWriter =
                Objects.requireNonNull(settingsWriter, "settings writer must not be null");
        runInBackground.addListener(
                (observable, wasOn, isOn) -> {
                    if (!loading) {
                        save(settings.withRunInBackground(isOn));
                    }
                });
    }

    /**
     * Shows the saved settings, once they have been read.
     *
     * @param saved the settings from disk
     * @param trayIsAvailable whether this desktop has a system tray
     */
    public void loaded(BackgroundSettings saved, boolean trayIsAvailable) {
        settings = Objects.requireNonNull(saved, "settings must not be null");
        trayAvailable.set(trayIsAvailable);
        note.set(trayIsAvailable ? AVAILABLE_NOTE : UNAVAILABLE_NOTE);
        showWithoutSaving(saved.runInBackground()); // the saved value isn't a change to save
    }

    /**
     * Decides what closing the window does.
     *
     * @return {@link CloseAction#HIDE} if Sonorune runs in the background, otherwise {@link
     *     CloseAction#ASK} while the reminder is on, else {@link CloseAction#QUIT}
     */
    public CloseAction closeRequested() {
        if (isRunningInBackground()) {
            return CloseAction.HIDE;
        }
        return settings.remindOnClose() ? CloseAction.ASK : CloseAction.QUIT;
    }

    /**
     * Returns whether to show the one-time "still recording" tray notification now, and remembers
     * that it was shown.
     *
     * @return true the first time the window is hidden, false afterwards
     */
    public boolean takeTrayHint() {
        if (settings.trayHintShown()) {
            return false;
        }
        save(settings.withTrayHintShown());
        return true;
    }

    /**
     * The user chose "Keep recording in the background" in the close notice: turns the setting on.
     *
     * @param dontRemindAgain whether "Don't remind me again" was checked
     */
    public void keepRecordingChosen(boolean dontRemindAgain) {
        BackgroundSettings chosen = settings.withRunInBackground(true);
        if (dontRemindAgain) {
            chosen = chosen.withRemindOnClose(false);
        }
        showWithoutSaving(true);
        save(chosen); // one save with both choices
    }

    /**
     * The user chose "Quit" in the close notice.
     *
     * @param dontRemindAgain whether "Don't remind me again" was checked
     */
    public void quitChosen(boolean dontRemindAgain) {
        if (dontRemindAgain) {
            save(settings.withRemindOnClose(false));
        }
    }

    /**
     * The user turned the setting on or off with the checkbox; saved in the background.
     *
     * @param enabled whether closing the window should keep Sonorune running
     */
    public void setRunInBackground(boolean enabled) {
        runInBackground.set(enabled);
    }

    /** Whether closing the window keeps Sonorune running; shown by the checkbox. */
    public ReadOnlyBooleanProperty runInBackgroundProperty() {
        return runInBackground.getReadOnlyProperty();
    }

    /** Whether this desktop has a system tray; without one, the setting can't be turned on. */
    public ReadOnlyBooleanProperty trayAvailableProperty() {
        return trayAvailable.getReadOnlyProperty();
    }

    /** A short explanation under the checkbox. */
    public ReadOnlyStringProperty noteProperty() {
        return note.getReadOnlyProperty();
    }

    /**
     * Decides whether the window opens at start, once the saved settings are {@link #loaded}.
     * Started by Windows at sign-in (ADR 0018) while running in the background, Sonorune starts
     * quietly in the system tray; every other start opens the window.
     *
     * @param startedAtLogin whether Windows started Sonorune at sign-in
     * @return true to open the window
     */
    public boolean showWindowAtStart(boolean startedAtLogin) {
        return !startedAtLogin || !isRunningInBackground();
    }

    /** Whether Sonorune should stay in the tray now: the setting is on and there is a tray. */
    public boolean isRunningInBackground() {
        return runInBackground.get() && trayAvailable.get();
    }

    private void showWithoutSaving(boolean value) {
        loading = true;
        try {
            runInBackground.set(value);
        } finally {
            loading = false;
        }
    }

    private void save(BackgroundSettings changed) {
        settings = changed;
        settingsWriter.run(
                "Saving the background settings",
                () -> {
                    saver.accept(changed);
                    return changed;
                },
                saved -> {},
                failure -> {
                    // Already logged; the setting still applies until Sonorune quits.
                });
    }
}
