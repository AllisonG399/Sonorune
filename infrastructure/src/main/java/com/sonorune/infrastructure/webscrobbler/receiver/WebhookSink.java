package com.sonorune.infrastructure.webscrobbler.receiver;

/**
 * Receives the body of every webhook request that passed the receiver's checks (method, token,
 * Origin, size), and decides the reply.
 *
 * <p>It is called on the receiver's thread <em>before</em> the reply is sent, so a scrobble can be
 * saved first (ADR 0008). Implementations must therefore be quick and must never do slow work such
 * as downloading artwork; that belongs on another thread, after the reply.
 *
 * <p>The receiver knows nothing about JSON, events, or databases. That is the sink's job (M5),
 * which keeps the HTTP code small and separately testable.
 */
@FunctionalInterface
public interface WebhookSink {

    /**
     * Handles one webhook body.
     *
     * @param body the raw request body, at most 64 KiB; JSON in UTF-8 when sent by Web Scrobbler
     * @return what was done, which decides the HTTP status
     */
    WebhookResult accept(byte[] body);
}
