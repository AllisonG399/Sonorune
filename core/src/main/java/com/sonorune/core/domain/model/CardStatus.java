package com.sonorune.core.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * What the GitHub card is doing, for the Settings section (ADR 0007).
 *
 * @param state the kind of status
 * @param message a plain explanation for the user; empty when there is nothing to explain
 * @param publishedAt when the card was last published (or found up to date), if ever
 * @param nextAttempt when Sonorune tries again, while retrying
 */
public record CardStatus(
        State state, String message, Optional<Instant> publishedAt, Optional<Instant> nextAttempt) {

    /** The kinds of status. */
    public enum State {
        /** The card is turned off. */
        OFF,
        /** Turned on, but something is missing: the repository or the token. */
        NEEDS_SETUP,
        /** Turned on and set up; nothing has been published yet. */
        WAITING,
        /** The card on GitHub is up to date. */
        PUBLISHED,
        /** The last try failed for a reason that may pass; Sonorune tries again. */
        RETRYING,
        /** The last try failed for a reason only the user can fix; no more tries until then. */
        STOPPED
    }

    /**
     * Validates the status.
     *
     * @throws NullPointerException if an argument is null
     */
    public CardStatus {
        Objects.requireNonNull(state, "state must not be null");
        Objects.requireNonNull(message, "message must not be null");
        Objects.requireNonNull(publishedAt, "published at must not be null");
        Objects.requireNonNull(nextAttempt, "next attempt must not be null");
    }
}
