package com.sonorune.app;

import javafx.application.Application;

/**
 * Plain entry point that starts the JavaFX application.
 *
 * <p>The main class must not extend {@link Application} when JavaFX is loaded from the
 * classpath; otherwise the JVM reports "JavaFX runtime components are missing".
 */
public final class Launcher {

    private Launcher() {}

    public static void main(String[] args) {
        Application.launch(SonoruneApplication.class, args);
    }
}
