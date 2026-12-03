package com.sonorune.infrastructure.filesystem;

import com.sonorune.infrastructure.webscrobbler.receiver.WebhookToken;
import java.util.Objects;

/**
 * The webhook receiver's settings (ADR 0008).
 *
 * <p>The generated {@code toString()} is safe to log: it prints the token through {@link
 * WebhookToken#toString()}, which hides the secret.
 *
 * @param token the secret in the webhook URL
 * @param port the loopback port the receiver listens on, from {@value #MIN_PORT} to {@value
 *     #MAX_PORT}
 */
public record WebhookSettings(WebhookToken token, int port) {

    /** The port used when none is configured, or the configured one is invalid. */
    public static final int DEFAULT_PORT = 47321;

    /** The lowest allowed port. Ports below 1024 need administrator rights on some systems. */
    public static final int MIN_PORT = 1024;

    /** The highest valid port. */
    public static final int MAX_PORT = 65535;

    /**
     * Validates the settings.
     *
     * @throws NullPointerException if {@code token} is null
     * @throws IllegalArgumentException if {@code port} is outside {@value #MIN_PORT}–{@value
     *     #MAX_PORT}
     */
    public WebhookSettings {
        Objects.requireNonNull(token, "token must not be null");
        if (!isValidPort(port)) {
            throw new IllegalArgumentException("port must be between 1024 and 65535, was " + port);
        }
    }

    /**
     * Returns whether {@code port} may be used by the receiver.
     *
     * @param port the port to check
     * @return {@code true} if it is from {@value #MIN_PORT} to {@value #MAX_PORT}
     */
    public static boolean isValidPort(int port) {
        return port >= MIN_PORT && port <= MAX_PORT;
    }
}
