package com.sonorune.infrastructure.webscrobbler.parser;

/**
 * Thrown when a webhook body isn't a usable Web Scrobbler payload: not JSON, not a JSON object,
 * values of the wrong type, or no {@code eventName}. The receiver replies 400 (ADR 0008, ADR 0009).
 */
public class MalformedPayloadException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates an exception for a problem found after parsing.
     *
     * @param message what is wrong
     */
    public MalformedPayloadException(String message) {
        super(message);
    }

    /**
     * Creates an exception that wraps the parser's error.
     *
     * @param message what is wrong
     * @param cause the JSON parser's error
     */
    public MalformedPayloadException(String message, Throwable cause) {
        super(message, cause);
    }
}
