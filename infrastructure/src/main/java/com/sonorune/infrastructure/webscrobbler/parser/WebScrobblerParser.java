package com.sonorune.infrastructure.webscrobbler.parser;

import java.util.Objects;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns a webhook body into a {@link WebScrobblerEvent} (ADR 0009).
 *
 * <ul>
 *   <li>Unknown fields are ignored, so new Web Scrobbler fields never break parsing.
 *   <li>Missing fields become {@code null}; the adapter decides what that means.
 *   <li>Anything that isn't a single JSON object with an {@code eventName} is rejected with {@link
 *       MalformedPayloadException}.
 * </ul>
 *
 * <p>The parser only reads the shape of the JSON. It doesn't know what events mean. It is
 * thread-safe: one instance can serve all receiver threads.
 */
public final class WebScrobblerParser {

    private final JsonMapper mapper =
            JsonMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    // "{...} garbage" must not be accepted just because it starts with valid JSON.
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();

    /**
     * Parses one webhook body.
     *
     * @param body the request body, UTF-8 JSON
     * @return the event; its {@code eventName} is never blank
     * @throws MalformedPayloadException if the body isn't a usable Web Scrobbler payload
     * @throws NullPointerException if {@code body} is null
     */
    public WebScrobblerEvent parse(byte[] body) {
        Objects.requireNonNull(body, "body must not be null");
        WebScrobblerEvent event;
        try {
            event = mapper.readValue(body, WebScrobblerEvent.class);
        } catch (JacksonException e) {
            throw new MalformedPayloadException(
                    "webhook body is not a valid Web Scrobbler payload", e);
        }
        if (event == null) {
            throw new MalformedPayloadException("webhook body is JSON null");
        }
        if (event.eventName() == null || event.eventName().isBlank()) {
            throw new MalformedPayloadException("webhook body has no eventName");
        }
        return event;
    }
}
