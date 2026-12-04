package com.sonorune.core.ports;

import com.sonorune.core.domain.model.CardToken;
import java.util.Optional;

/**
 * Keeps the GitHub card's token in the operating system's secure storage (ADR 0007, ADR 0017):
 * Windows Credential Manager, the macOS Keychain, or the Linux Secret Service. Never a file, never
 * the settings, never a log.
 *
 * <p>All methods may block briefly while the system's storage answers: don't call them on the
 * JavaFX Application Thread.
 */
public interface CardTokenStore {

    /**
     * Saves the token, replacing any saved before.
     *
     * @param token the token
     * @throws CardTokenStoreException if it can't be saved
     */
    void save(CardToken token);

    /**
     * Returns the saved token.
     *
     * @return the token, or empty if none is saved (or the saved one isn't a valid token)
     * @throws CardTokenStoreException if the secure storage can't be read
     */
    Optional<CardToken> load();

    /**
     * Removes the saved token. Does nothing if none is saved.
     *
     * @throws CardTokenStoreException if it can't be removed
     */
    void remove();
}
