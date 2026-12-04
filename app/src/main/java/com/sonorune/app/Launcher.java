package com.sonorune.app;

import com.sonorune.infrastructure.filesystem.AppDataPaths;
import javafx.application.Application;

/**
 * Plain entry point that starts the JavaFX application.
 *
 * <p>The main class must not extend {@link Application} when JavaFX is loaded from the classpath;
 * otherwise the JVM reports "JavaFX runtime components are missing".
 *
 * <p>Before anything logs, it tells the logging setup ({@code logback.xml}) where the log folder is
 * (ADR 0013), because the logging library reads its configuration on first use.
 */
public final class Launcher {

    /** The system property that holds the log folder; read by {@code logback.xml}. */
    public static final String LOG_DIRECTORY_PROPERTY = "sonorune.logDirectory";

    private Launcher() {}

    public static void main(String[] args) {
        if (System.getProperty(LOG_DIRECTORY_PROPERTY) == null) {
            System.setProperty(
                    LOG_DIRECTORY_PROPERTY,
                    AppDataPaths.forCurrentSystem().logDirectory().toString());
        }
        Application.launch(SonoruneApplication.class, args);
    }
}
