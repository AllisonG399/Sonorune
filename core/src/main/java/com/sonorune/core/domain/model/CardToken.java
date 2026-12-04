package com.sonorune.core.domain.model;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The GitHub token that lets Sonorune publish the music card (ADR 0007, ADR 0017): a fine-grained
 * personal access token limited to one repository with "Contents: read and write".
 *
 * <p>It is a secret. {@link #toString()} never reveals it, so it can't end up in a log or an error
 * message by accident; only {@link #value()} gives it out, for the one HTTP header that needs it.
 */
public final class CardToken {

    /** Letters, digits, and underscores, as in GitHub's token formats (ghp_…, github_pat_…). */
    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_]{20,255}");

    private final String value;

    private CardToken(String value) {
        this.value = value;
    }

    /**
     * Checks and wraps a token, for example one pasted into the Settings section. Surrounding
     * whitespace, as copied along with a token, is removed.
     *
     * @param value the token text
     * @return the token
     * @throws NullPointerException if {@code value} is null
     * @throws IllegalArgumentException if it doesn't look like a GitHub token; the message never
     *     contains the value
     */
    public static CardToken of(String value) {
        String token = Objects.requireNonNull(value, "token must not be null").strip();
        if (!FORMAT.matcher(token).matches()) {
            throw new IllegalArgumentException(
                    "this doesn't look like a GitHub token: it should be 20 to 255 letters, digits,"
                            + " and underscores, such as github_pat_…");
        }
        return new CardToken(token);
    }

    /**
     * Returns the secret itself. Use it only to authenticate to GitHub; never log it.
     *
     * @return the token text
     */
    public String value() {
        return value;
    }

    /** Never reveals the token. */
    @Override
    public String toString() {
        return "CardToken[redacted]";
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CardToken token && value.equals(token.value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }
}
