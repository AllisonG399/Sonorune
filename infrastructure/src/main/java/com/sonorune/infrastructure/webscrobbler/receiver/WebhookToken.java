package com.sonorune.infrastructure.webscrobbler.receiver;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The secret in the webhook URL that proves a request comes from the user's Web Scrobbler (ADR
 * 0005): 128 random bits, written as 32 lowercase hex characters.
 *
 * <p>Two rules protect the secret:
 *
 * <ul>
 *   <li>{@link #matches(String)} compares in constant time. {@code String.equals} stops at the
 *       first different character, so by timing many requests an attacker could discover the token
 *       one character at a time.
 *   <li>{@link #toString()} never shows the token, so it can't leak into a log by accident. Use
 *       {@link #value()} only where the real value is needed: the settings file and the URL shown
 *       to the user.
 * </ul>
 *
 * <p>This is deliberately a class, not a record: a record would generate a {@code toString} that
 * prints the value and an {@code equals} that isn't constant-time.
 */
public final class WebhookToken {

    private static final int BYTES = 16; // 128 bits
    private static final Pattern FORMAT = Pattern.compile("[0-9a-f]{32}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String value;

    private WebhookToken(String value) {
        this.value = value;
    }

    /**
     * Creates a new random token.
     *
     * @return a token from a cryptographically strong random source
     */
    public static WebhookToken generate() {
        byte[] bytes = new byte[BYTES];
        RANDOM.nextBytes(bytes);
        return new WebhookToken(HexFormat.of().formatHex(bytes));
    }

    /**
     * Restores a token from its stored text, for example from the settings file.
     *
     * @param value 32 lowercase hex characters
     * @return the token
     * @throws NullPointerException if {@code value} is null
     * @throws IllegalArgumentException if {@code value} isn't 32 lowercase hex characters (the
     *     message never includes the value)
     */
    public static WebhookToken of(String value) {
        Objects.requireNonNull(value, "token must not be null");
        if (!FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("token must be 32 lowercase hex characters");
        }
        return new WebhookToken(value);
    }

    /**
     * Checks whether {@code candidate}, for example the last part of a request's path, is this
     * token. Takes the same time however many characters match.
     *
     * @param candidate the text to check; may be null
     * @return {@code true} only if {@code candidate} is exactly this token
     */
    public boolean matches(String candidate) {
        if (candidate == null) {
            return false;
        }
        return MessageDigest.isEqual(
                value.getBytes(StandardCharsets.US_ASCII),
                candidate.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Returns the secret itself. Only for storing it in the settings file and building the URL
     * shown to the user; never log it.
     *
     * @return the 32 hex characters
     */
    public String value() {
        return value;
    }

    /** Returns a placeholder, never the token, so it can't end up in logs. */
    @Override
    public String toString() {
        return "WebhookToken[***]";
    }
}
