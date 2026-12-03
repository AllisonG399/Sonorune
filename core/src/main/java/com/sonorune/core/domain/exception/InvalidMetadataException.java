package com.sonorune.core.domain.exception;

/**
 * Thrown when a <em>required</em> piece of song metadata is missing or invalid, for example a blank
 * track title or a blank artist name. Such a play can't be recorded.
 *
 * <p>Invalid <em>optional</em> values (a negative duration, a non-HTTPS artwork URL) are not
 * reported with this exception: callers treat them as absent, so the play is still recorded.
 *
 * <p>This exception is unchecked. It is thrown while building domain objects from incoming data,
 * and is caught in one place: the event processor, which logs the rejected play and carries on, so
 * one bad payload never stops the receiver.
 */
public class InvalidMetadataException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates an exception for a problem detected directly.
     *
     * @param message what is wrong, for example {@code "track title must not be blank"}
     */
    public InvalidMetadataException(String message) {
        super(message);
    }

    /**
     * Creates an exception that wraps the error that revealed the problem.
     *
     * @param message what is wrong
     * @param cause the underlying error, for example an {@link IllegalArgumentException} from a
     *     value object
     */
    public InvalidMetadataException(String message, Throwable cause) {
        super(message, cause);
    }
}
