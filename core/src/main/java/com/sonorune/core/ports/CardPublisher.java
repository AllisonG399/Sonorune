package com.sonorune.core.ports;

import com.sonorune.core.domain.model.CardDestination;
import com.sonorune.core.domain.model.CardToken;

/**
 * Publishes the music card to a file in a GitHub repository (ADR 0007).
 *
 * <p>Blocks while it talks to GitHub: never call it on the JavaFX Application Thread.
 */
public interface CardPublisher {

    /** What publishing did. */
    enum Outcome {
        /** The file was created or changed. */
        PUBLISHED,
        /** GitHub already had exactly this card: nothing was committed. */
        UNCHANGED
    }

    /**
     * Puts {@code svg} into the destination file, unless it is already there.
     *
     * @param destination the repository, file, and branch
     * @param svg the card
     * @param token the token that allows writing to the repository
     * @return whether a commit was made
     * @throws CardPublishException if it didn't work; its reason says whether trying again later
     *     can help, and its message explains it in plain words without the token
     */
    Outcome publish(CardDestination destination, String svg, CardToken token);
}
