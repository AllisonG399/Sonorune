package com.sonorune.infrastructure.webscrobbler.receiver;

/**
 * What a {@link WebhookSink} did with a request, and therefore what the receiver replies (ADR
 * 0008).
 */
public enum WebhookResult {

    /**
     * Handled: a scrobble was saved or was a duplicate, playback state was updated, the event was
     * ignored on purpose, or the play was rejected for unusable metadata. Replies 200.
     */
    ACCEPTED(200),

    /** The body isn't a Web Scrobbler payload (malformed JSON). Replies 400. */
    MALFORMED(400),

    /**
     * Sonorune couldn't handle a valid request, for example because saving failed. Replies 500, so
     * Web Scrobbler shows an error instead of silently losing the play.
     */
    FAILED(500);

    private final int statusCode;

    WebhookResult(int statusCode) {
        this.statusCode = statusCode;
    }

    /**
     * Returns the HTTP status code sent to Web Scrobbler.
     *
     * @return 200, 400, or 500
     */
    public int statusCode() {
        return statusCode;
    }
}
