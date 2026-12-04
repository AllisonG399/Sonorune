package com.sonorune.infrastructure.filesystem;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Where Sonorune keeps its data on this computer, following each operating system's convention.
 *
 * <table>
 *   <caption>Data directory per operating system</caption>
 *   <tr><th>OS</th><th>Directory</th></tr>
 *   <tr><td>Windows</td><td>{@code %LOCALAPPDATA%\Sonorune}, or {@code
 *       <home>\AppData\Local\Sonorune} if {@code LOCALAPPDATA} isn't set</td></tr>
 *   <tr><td>macOS</td><td>{@code ~/Library/Application Support/Sonorune}</td></tr>
 *   <tr><td>Linux and others</td><td>{@code $XDG_DATA_HOME/sonorune}, or {@code
 *       ~/.local/share/sonorune} if {@code XDG_DATA_HOME} isn't set or isn't absolute</td></tr>
 * </table>
 *
 * <p>This class only calculates paths; it never creates or touches files. The OS name, environment
 * variables, and home directory are passed in, so every platform's rules can be tested on any
 * machine. Use {@link #forCurrentSystem()} for the real values.
 */
public final class AppDataPaths {

    private static final String APP_NAME = "Sonorune";
    private static final String APP_NAME_LINUX = "sonorune";
    private static final String DATABASE_FILE_NAME = "sonorune.db";
    private static final String ARTWORK_DIRECTORY_NAME = "artwork";
    private static final String LOG_DIRECTORY_NAME = "logs";
    private static final String PENDING_PLAYS_FILE_NAME = "pending-plays.jsonl";
    private static final String BACKUP_DIRECTORY_NAME = "backups";

    private final String osName; // Which OS's rules to use
    private final Map<String, String> environment; // To look up LOCALAPPDATA or XDG_DATA_HOME
    private final Path userHome; // For the macOS and Linux fallbacks

    /**
     * Creates the paths for the given system.
     *
     * @param osName the operating system name, as in the {@code os.name} system property
     * @param environment the environment variables
     * @param userHome the user's home directory
     * @throws NullPointerException if any argument is null
     */
    public AppDataPaths(String osName, Map<String, String> environment, Path userHome) {
        this.osName = Objects.requireNonNull(osName, "os name must not be null");
        this.environment =
                Map.copyOf(Objects.requireNonNull(environment, "environment must not be null"));
        this.userHome = Objects.requireNonNull(userHome, "user home must not be null");
    }

    /**
     * Creates the paths for the computer Sonorune is running on.
     *
     * @return the paths for the current operating system and user
     */
    public static AppDataPaths forCurrentSystem() {
        return new AppDataPaths(
                System.getProperty("os.name"),
                System.getenv(),
                Path.of(System.getProperty("user.home")));
    }

    /**
     * Returns the directory that holds all of Sonorune's data. It may not exist yet.
     *
     * @return the data directory
     */
    public Path dataDirectory() {
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return windowsDirectory();
        }
        if (os.contains("mac")) {
            return macDirectory();
        }
        return linuxDirectory();
    }

    /**
     * Returns the SQLite database file inside the {@link #dataDirectory() data directory}.
     *
     * @return the database file path
     */
    public Path databaseFile() {
        return dataDirectory().resolve(DATABASE_FILE_NAME);
    }

    /**
     * Returns the folder for downloaded album artwork inside the {@link #dataDirectory() data
     * directory} (ADR 0010). It may not exist yet. Deleting it is safe: covers are downloaded again
     * when needed.
     *
     * @return the artwork cache folder
     */
    public Path artworkCacheDirectory() {
        return dataDirectory().resolve(ARTWORK_DIRECTORY_NAME);
    }

    /**
     * Returns the folder for Sonorune's log files inside the {@link #dataDirectory() data
     * directory} (ADR 0013). It may not exist yet; the logging library creates it.
     *
     * @return the log folder
     */
    public Path logDirectory() {
        return dataDirectory().resolve(LOG_DIRECTORY_NAME);
    }

    /**
     * Returns the file of plays waiting to be saved to the history, inside the {@link
     * #dataDirectory() data directory}. It exists only while plays are waiting.
     *
     * @return the pending plays file
     */
    public Path pendingPlaysFile() {
        return dataDirectory().resolve(PENDING_PLAYS_FILE_NAME);
    }

    /**
     * Returns the folder for database backups made before schema upgrades (ADR 0016). It may not
     * exist yet.
     *
     * @return the backup folder
     */
    public Path backupDirectory() {
        return dataDirectory().resolve(BACKUP_DIRECTORY_NAME);
    }

    private Path windowsDirectory() {
        String localAppData = environment.get("LOCALAPPDATA");
        if (isPresent(localAppData)) {
            return Path.of(localAppData, APP_NAME);
        }
        return userHome.resolve("AppData").resolve("Local").resolve(APP_NAME);
    }

    private Path macDirectory() {
        return userHome.resolve("Library").resolve("Application Support").resolve(APP_NAME);
    }

    private Path linuxDirectory() {
        // The XDG Base Directory spec says relative values must be ignored.
        String xdgDataHome = environment.get("XDG_DATA_HOME");
        if (isPresent(xdgDataHome) && Path.of(xdgDataHome).isAbsolute()) {
            return Path.of(xdgDataHome, APP_NAME_LINUX);
        }
        return userHome.resolve(".local").resolve("share").resolve(APP_NAME_LINUX);
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isBlank();
    }
}
