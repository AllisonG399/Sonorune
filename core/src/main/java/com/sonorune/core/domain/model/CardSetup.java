package com.sonorune.core.domain.model;

import java.util.Objects;
import java.util.Optional;

/**
 * The user's settings for the GitHub music card (ADR 0007): whether it is published, and where. The
 * token is kept separately, in the system's secure storage (ADR 0017).
 *
 * @param enabled whether Sonorune publishes the card; off by default
 * @param destination where to publish it, once the user has entered it
 */
public record CardSetup(boolean enabled, Optional<CardDestination> destination) {

    /** A new installation: off, nowhere. */
    public static final CardSetup OFF = new CardSetup(false, Optional.empty());

    /**
     * Validates the setup.
     *
     * @throws NullPointerException if {@code destination} is null
     */
    public CardSetup {
        Objects.requireNonNull(destination, "destination must not be null; use Optional.empty()");
    }
}
