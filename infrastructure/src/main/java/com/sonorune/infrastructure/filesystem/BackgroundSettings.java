package com.sonorune.infrastructure.filesystem;

/**
 * The settings for running in the background (ADR 0012), as stored in {@code sonorune.properties}.
 *
 * @param runInBackground whether closing the window keeps Sonorune running in the system tray; off
 *     by default
 * @param remindOnClose whether closing the window, with {@code runInBackground} off, first warns
 *     that recording stops; on until the user picks "Don't remind me again"
 * @param trayHintShown whether the one-time "still recording" tray notification has been shown
 */
public record BackgroundSettings(
        boolean runInBackground, boolean remindOnClose, boolean trayHintShown) {

    /** The settings of a new installation: off, with the reminder on and no hint shown yet. */
    public static final BackgroundSettings DEFAULTS = new BackgroundSettings(false, true, false);

    /**
     * Returns these settings with running in the background turned on or off.
     *
     * @param enabled the new value
     * @return the changed settings
     */
    public BackgroundSettings withRunInBackground(boolean enabled) {
        return new BackgroundSettings(enabled, remindOnClose, trayHintShown);
    }

    /**
     * Returns these settings with the close reminder turned on or off.
     *
     * @param remind the new value
     * @return the changed settings
     */
    public BackgroundSettings withRemindOnClose(boolean remind) {
        return new BackgroundSettings(runInBackground, remind, trayHintShown);
    }

    /**
     * Returns these settings with the tray hint marked as shown.
     *
     * @return the changed settings
     */
    public BackgroundSettings withTrayHintShown() {
        return new BackgroundSettings(runInBackground, remindOnClose, true);
    }
}
