package com.sonorune.core.ports;

/**
 * The system's secure storage couldn't save, read, or remove the GitHub card's token (ADR 0017).
 * The message explains what happened in plain words and never contains the token.
 */
public class CardTokenStoreException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message what went wrong; must not contain the token
     */
    public CardTokenStoreException(String message) {
        super(message);
    }

    /**
     * Creates the exception with its cause.
     *
     * @param message what went wrong; must not contain the token
     * @param cause the underlying failure
     */
    public CardTokenStoreException(String message, Throwable cause) {
        super(message, cause);
    }
}
