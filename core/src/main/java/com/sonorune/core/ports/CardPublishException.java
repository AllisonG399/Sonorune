package com.sonorune.core.ports;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Publishing the music card didn't work (ADR 0007). The {@linkplain #reason() reason} tells whether
 * trying again later can help; the message explains it for the user and never contains the token.
 */
public final class CardPublishException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Why publishing failed. */
    public enum Reason {
        /** GitHub rejected the token: wrong, expired, or revoked. A new token is needed. */
        BAD_TOKEN(false),
        /** The token isn't allowed to change this repository. Its permissions must change. */
        NO_ACCESS(false),
        /** The repository, file location, or branch doesn't exist (or can't be seen). */
        NOT_FOUND(false),
        /** GitHub asked to slow down; try again after {@link #retryAfter()}. */
        RATE_LIMITED(true),
        /** The file changed on GitHub at the same moment; try again later. */
        CONFLICT(true),
        /** GitHub or the network had a problem (offline, timeout, a server error). */
        UNAVAILABLE(true);

        private final boolean retryable;

        Reason(boolean retryable) {
            this.retryable = retryable;
        }

        /** Whether trying again later can help, without the user changing anything. */
        public boolean isRetryable() {
            return retryable;
        }
    }

    private final Reason reason;
    private final transient Optional<Instant> retryAfter;

    /**
     * Creates the exception.
     *
     * @param reason why it failed
     * @param message a plain explanation; must not contain the token
     * @param retryAfter when trying again makes sense, if GitHub said so
     */
    public CardPublishException(Reason reason, String message, Optional<Instant> retryAfter) {
        super(message);
        this.reason = Objects.requireNonNull(reason, "reason must not be null");
        this.retryAfter = Objects.requireNonNull(retryAfter, "retry after must not be null");
    }

    /** Why publishing failed. */
    public Reason reason() {
        return reason;
    }

    /** When GitHub said trying again makes sense, if it did. */
    public Optional<Instant> retryAfter() {
        return retryAfter;
    }
}
