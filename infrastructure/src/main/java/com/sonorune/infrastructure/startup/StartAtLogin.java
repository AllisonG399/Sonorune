package com.sonorune.infrastructure.startup;

/**
 * "Start Sonorune when I sign in to Windows" (ADR 0018). Off by default; only the installed app on
 * Windows offers it.
 *
 * <p>Turned on, Windows starts Sonorune with {@value #LOGIN_ARGUMENT} when the user signs in; with
 * "Keep recording when the window is closed" on, Sonorune then starts quietly in the system tray.
 * The methods touch the registry, so call them off the JavaFX Application Thread.
 */
public interface StartAtLogin {

    /** The argument Windows passes to Sonorune when it starts it at sign-in. */
    String LOGIN_ARGUMENT = "--login";

    /** Where the setting stands. */
    enum Status {
        /** Sonorune starts when the user signs in. */
        ON,
        /** Sonorune doesn't start at sign-in. */
        OFF,
        /**
         * Sonorune's entry is there, but turned off in Windows' Startup apps settings (or Task
         * Manager). Turning the setting on in Sonorune turns it back on.
         */
        OFF_IN_WINDOWS,
        /** Not offered: Sonorune runs from source, not from the installed app. */
        NOT_INSTALLED,
        /** Not offered: this isn't Windows. */
        NOT_WINDOWS;

        /** Whether the setting can be changed. */
        public boolean isAvailable() {
            return this == ON || this == OFF || this == OFF_IN_WINDOWS;
        }
    }

    /**
     * Reads where the setting stands. If Sonorune's entry points somewhere else than this Sonorune
     * (for example after it moved), the entry is corrected.
     *
     * @return the status
     * @throws StartAtLoginException if the registry couldn't be read
     */
    Status status();

    /**
     * Turns starting at sign-in on or off.
     *
     * @param enabled whether Sonorune should start when the user signs in
     * @throws StartAtLoginException if the registry couldn't be changed
     * @throws IllegalStateException if the setting isn't available here
     */
    void setEnabled(boolean enabled);

    /**
     * The setting for this computer: Windows' registry for the installed app, or a setting that
     * isn't available (on other systems, or when running from source).
     *
     * @return the setting
     */
    static StartAtLogin forCurrentSystem() {
        return WindowsStartAtLogin.forSystem(
                System.getProperty("os.name", ""), System.getProperty("jpackage.app-path"));
    }
}
