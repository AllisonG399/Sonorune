package com.sonorune.app;

import com.sonorune.app.ui.errors.UncaughtErrorHandler;
import com.sonorune.infrastructure.filesystem.AppDataPaths;
import com.sonorune.infrastructure.filesystem.SingleInstance;
import com.sonorune.infrastructure.startup.StartAtLogin;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import javafx.application.Application;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Plain entry point that starts the JavaFX application.
 *
 * <p>The main class must not extend {@link Application} when JavaFX is loaded from the classpath;
 * otherwise the JVM reports "JavaFX runtime components are missing".
 *
 * <p>Before anything logs, it tells the logging setup ({@code logback.xml}) where the log folder is
 * (ADR 0013), because the logging library reads its configuration on first use. Then it installs
 * the crash safety net, so an error no code caught is logged on every thread from the start; the
 * application later adds the error banner to it.
 *
 * <p>Only one Sonorune runs at a time ({@link SingleInstance}): if one is already running, this
 * launch asks it to show its window and exits, without opening a window or touching the port. A
 * start by Windows at sign-in ({@value StartAtLogin#LOGIN_ARGUMENT}, ADR 0018) leaves a running
 * Sonorune as it is.
 */
public final class Launcher {

    /** The system property that holds the log folder; read by {@code logback.xml}. */
    public static final String LOG_DIRECTORY_PROPERTY = "sonorune.logDirectory";

    private Launcher() {}

    public static void main(String[] args) {
        AppDataPaths paths = AppDataPaths.forCurrentSystem();
        if (System.getProperty(LOG_DIRECTORY_PROPERTY) == null) {
            System.setProperty(LOG_DIRECTORY_PROPERTY, paths.logDirectory().toString());
        }
        // Only now may anything log: the logging setup needs the property above.
        Logger log = LoggerFactory.getLogger(Launcher.class);
        Thread.setDefaultUncaughtExceptionHandler(
                new UncaughtErrorHandler(Platform::isFxApplicationThread, Runnable::run, () -> {}));

        Path dataDirectory = paths.dataDirectory();
        Optional<SingleInstance> instance;
        try {
            instance = SingleInstance.tryAcquire(dataDirectory);
        } catch (UncheckedIOException e) {
            // Better to run without the guard than not at all.
            log.warn("Couldn't check for another running Sonorune; starting anyway", e);
            SonoruneApplication.useSingleInstance(null);
            Application.launch(SonoruneApplication.class, args);
            return;
        }
        if (instance.isEmpty()) {
            if (List.of(args).contains(StartAtLogin.LOGIN_ARGUMENT)) {
                log.info("Sonorune is already running; nothing to start at sign-in");
                return;
            }
            log.info("Sonorune is already running; asking it to show its window");
            try {
                SingleInstance.requestShow(dataDirectory);
            } catch (UncheckedIOException e) {
                log.error("Couldn't ask the running Sonorune to show its window", e);
            }
            return;
        }
        SonoruneApplication.useSingleInstance(instance.get());
        Application.launch(SonoruneApplication.class, args);
    }
}
