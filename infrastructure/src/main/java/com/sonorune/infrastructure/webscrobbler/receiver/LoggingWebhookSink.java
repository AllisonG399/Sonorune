package com.sonorune.infrastructure.webscrobbler.receiver;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A temporary {@link WebhookSink} for M4: it logs that a webhook arrived and accepts it. M5
 * replaces it with the real parser and event processor.
 */
public final class LoggingWebhookSink implements WebhookSink {

    private static final Logger LOG = LoggerFactory.getLogger(LoggingWebhookSink.class);

    @Override
    public WebhookResult accept(byte[] body) {
        LOG.info(
                "Received a Web Scrobbler webhook ({} bytes); processing arrives in M5",
                body.length);
        return WebhookResult.ACCEPTED;
    }
}
