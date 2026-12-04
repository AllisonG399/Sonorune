package com.sonorune.infrastructure.webscrobbler.adapter;

import com.sonorune.core.application.service.PlayOutcome;
import com.sonorune.core.application.service.PlayRecorder;
import com.sonorune.core.application.service.PlaybackTracker;
import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.infrastructure.webscrobbler.parser.MalformedPayloadException;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerEvent;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerParser;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerSong;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookResult;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookSink;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The real {@link WebhookSink}: parses a webhook body, routes it by event, and decides the reply.
 * All of ADR 0008's reply rules live here:
 *
 * <table>
 *   <caption>What happens to each event</caption>
 *   <tr><th>Event</th><th>Action</th><th>Reply</th></tr>
 *   <tr><td>malformed body</td><td>nothing</td><td>400</td></tr>
 *   <tr><td>{@code scrobble}</td><td>each play saved (or found to be a duplicate)</td><td>200</td></tr>
 *   <tr><td>{@code scrobble}, a play has unusable metadata</td><td>that play logged and
 *       skipped; the others are still saved</td><td>200</td></tr>
 *   <tr><td>{@code scrobble}, saving to the history failed</td><td>the play is kept as a
 *       pending play and saved later (M8); the others are still tried</td><td>200</td></tr>
 *   <tr><td>{@code scrobble}, the play couldn't even be kept</td><td>logged; the other plays are
 *       still tried</td><td>500</td></tr>
 *   <tr><td>{@code nowplaying}, {@code paused}, {@code resumedplaying}</td><td>playback state
 *       updated in memory</td><td>200</td></tr>
 *   <tr><td>{@code loved}, anything else</td><td>ignored</td><td>200</td></tr>
 * </table>
 *
 * <p>Runs on the receiver's thread before the reply, so a scrobble is saved before Web Scrobbler
 * hears "OK". It does no slow work itself.
 */
public final class WebScrobblerSink implements WebhookSink {

    private static final Logger LOG = LoggerFactory.getLogger(WebScrobblerSink.class);

    private final WebScrobblerParser parser;
    private final WebScrobblerAdapter adapter;
    private final PlayRecorder recorder;
    private final PlaybackTracker playback;

    /**
     * Creates the sink.
     *
     * @param parser reads webhook bodies
     * @param adapter turns songs into plays
     * @param recorder saves plays, or keeps them for later if the history can't be written
     * @param playback remembers what is playing now
     * @throws NullPointerException if any argument is null
     */
    public WebScrobblerSink(
            WebScrobblerParser parser,
            WebScrobblerAdapter adapter,
            PlayRecorder recorder,
            PlaybackTracker playback) {
        this.parser = Objects.requireNonNull(parser, "parser must not be null");
        this.adapter = Objects.requireNonNull(adapter, "adapter must not be null");
        this.recorder = Objects.requireNonNull(recorder, "recorder must not be null");
        this.playback = Objects.requireNonNull(playback, "playback must not be null");
    }

    @Override
    public WebhookResult accept(byte[] body) {
        WebScrobblerEvent event;
        try {
            event = parser.parse(body);
        } catch (MalformedPayloadException e) {
            LOG.warn("Rejected a malformed webhook body: {}", e.getMessage());
            return WebhookResult.MALFORMED;
        }
        // One line per event, so "did Web Scrobbler send anything?" is always answerable.
        LOG.info("Received a '{}' webhook", event.eventName());
        return switch (event.eventName().toLowerCase(Locale.ROOT)) {
            case "scrobble" -> scrobble(event);
            case "nowplaying", "paused", "resumedplaying" -> playback(event);
            default -> {
                LOG.debug("Ignored a '{}' webhook", event.eventName());
                yield WebhookResult.ACCEPTED;
            }
        };
    }

    private WebhookResult scrobble(WebScrobblerEvent event) {
        Iterable<WebScrobblerSong> songs;
        try {
            songs = adapter.songsOf(event);
        } catch (InvalidMetadataException e) {
            LOG.warn("Skipped a scrobble: {}", e.getMessage());
            return WebhookResult.ACCEPTED;
        }
        boolean storageFailed = false;
        for (WebScrobblerSong song : songs) {
            try {
                PlayOutcome outcome = recorder.record(adapter.toPlayReport(song, event.time()));
                if (outcome == PlayOutcome.PENDING) {
                    // Kept safely and saved later: for Web Scrobbler, that's a success.
                    LOG.info("Kept a play to save later");
                }
            } catch (InvalidMetadataException e) {
                // Retrying can't fix missing metadata, so this isn't an error for Web Scrobbler.
                LOG.warn("Skipped a play with unusable metadata: {}", e.getMessage());
            } catch (RepositoryException e) {
                LOG.error("Could neither save nor keep a play; it is lost", e);
                storageFailed = true;
            }
        }
        return storageFailed ? WebhookResult.FAILED : WebhookResult.ACCEPTED;
    }

    private WebhookResult playback(WebScrobblerEvent event) {
        if (event.data() == null || event.data().song() == null) {
            LOG.debug("Ignored a '{}' webhook without a song", event.eventName());
            return WebhookResult.ACCEPTED;
        }
        PlayReport song;
        try {
            song = adapter.toPlayReport(event.data().song(), event.time());
        } catch (InvalidMetadataException e) {
            LOG.debug("Ignored a '{}' webhook: {}", event.eventName(), e.getMessage());
            return WebhookResult.ACCEPTED;
        }
        Instant sentAt = event.time() == null ? null : Instant.ofEpochMilli(event.time());
        switch (event.eventName().toLowerCase(Locale.ROOT)) {
            case "paused" -> playback.paused(song, sentAt);
            case "resumedplaying" -> playback.resumed(song, sentAt);
            default -> playback.nowPlaying(song, sentAt);
        }
        return WebhookResult.ACCEPTED;
    }
}
