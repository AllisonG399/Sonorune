package com.sonorune.infrastructure.startup;

/**
 * The start-at-login setting couldn't be read or changed, for example because Windows refused
 * access to the registry. The message is fit to show the user.
 */
public final class StartAtLoginException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message what couldn't be done, for the user
     * @param cause the underlying failure
     */
    public StartAtLoginException(String message, Throwable cause) {
        super(message, cause);
    }
}
