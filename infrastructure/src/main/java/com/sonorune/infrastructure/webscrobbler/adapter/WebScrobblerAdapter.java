package com.sonorune.infrastructure.webscrobbler.adapter;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.ArtworkUrls;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.infrastructure.webscrobbler.parser.ParsedSong;
import com.sonorune.infrastructure.webscrobbler.parser.ProcessedSong;
import com.sonorune.infrastructure.webscrobbler.parser.SongConnector;
import com.sonorune.infrastructure.webscrobbler.parser.SongMetadata;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerData;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerEvent;
import com.sonorune.infrastructure.webscrobbler.parser.WebScrobblerSong;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns parsed Web Scrobbler payloads into Sonorune's provider-neutral {@link PlayReport}s.
 *
 * <p>This is the Adapter pattern: Web Scrobbler's field names and quirks stop here, and {@code
 * core} never sees them. The mapping follows the table in {@code
 * docs/integrations/web-scrobbler.md}:
 *
 * <ul>
 *   <li>Text prefers {@code processed} (Web Scrobbler's corrections) and falls back to {@code
 *       parsed}. Blank text counts as absent.
 *   <li>The start time is {@code metadata.startTimestamp} (seconds), falling back to the request
 *       {@code time} (milliseconds), with a warning.
 *   <li>Artwork is the first <em>usable</em> URL (absolute {@code https}) of the page artwork, then
 *       the Last.fm artwork.
 * </ul>
 *
 * <p>Values are never invented. A play without a title, artist, or start time reaches {@link
 * PlayReport}, which rejects it with {@link InvalidMetadataException}.
 */
public final class WebScrobblerAdapter {

    private static final Logger LOG = LoggerFactory.getLogger(WebScrobblerAdapter.class);

    /**
     * Returns the plays in a {@code scrobble} event: every entry of {@code data.songs}, or {@code
     * data.song} if there is no list. Map each with {@link #toPlayReport} separately, so one bad
     * song doesn't lose the others.
     *
     * @param event a parsed {@code scrobble} event
     * @return the songs, in the order Web Scrobbler sent them; never empty
     * @throws InvalidMetadataException if the event has no song
     */
    public List<WebScrobblerSong> songsOf(WebScrobblerEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        WebScrobblerData data = event.data();
        if (data != null && data.songs() != null && !data.songs().isEmpty()) {
            return data.songs();
        }
        if (data != null && data.song() != null) {
            return List.of(data.song());
        }
        throw new InvalidMetadataException(event.eventName() + " event has no song");
    }

    /**
     * Returns one {@link PlayReport} per play in a {@code scrobble} event (see {@link #songsOf}).
     * All-or-nothing: if any song is unusable, this throws. The sink uses {@link #songsOf} instead,
     * so it can keep the good plays.
     *
     * @param event a parsed {@code scrobble} event
     * @return the plays, in the order Web Scrobbler sent them; never empty
     * @throws InvalidMetadataException if the event has no song, or a song lacks a title, artist,
     *     or start time
     */
    public List<PlayReport> toPlayReports(WebScrobblerEvent event) {
        List<WebScrobblerSong> songs = songsOf(event);
        List<PlayReport> reports = new ArrayList<>(songs.size());
        for (WebScrobblerSong song : songs) {
            reports.add(toPlayReport(song, event.time()));
        }
        return List.copyOf(reports);
    }

    /**
     * Turns one song into a {@link PlayReport}.
     *
     * @param song the song
     * @param eventTime the request's {@code time} in epoch milliseconds, used only if the song has
     *     no start time; may be null
     * @return the play
     * @throws InvalidMetadataException if the song lacks a title, artist, or start time
     */
    public PlayReport toPlayReport(WebScrobblerSong song, Long eventTime) {
        Objects.requireNonNull(song, "song must not be null");
        ProcessedSong processed = song.processed();
        ParsedSong parsed = song.parsed();
        SongMetadata metadata = song.metadata();
        SongConnector connector = song.connector();

        return new PlayReport(
                firstText(processed, ProcessedSong::track, parsed, ParsedSong::track).orElse(null),
                firstText(processed, ProcessedSong::artist, parsed, ParsedSong::artist)
                        .orElse(null),
                firstText(processed, ProcessedSong::album, parsed, ParsedSong::album),
                firstText(processed, ProcessedSong::albumArtist, parsed, ParsedSong::albumArtist),
                duration(processed, parsed),
                artwork(parsed, metadata),
                startTime(metadata, eventTime),
                Optional.ofNullable(connector).map(SongConnector::id));
    }

    private static Optional<String> firstText(
            ProcessedSong processed,
            Function<ProcessedSong, String> fromProcessed,
            ParsedSong parsed,
            Function<ParsedSong, String> fromParsed) {
        return text(Optional.ofNullable(processed).map(fromProcessed))
                .or(() -> text(Optional.ofNullable(parsed).map(fromParsed)));
    }

    private static Optional<String> text(Optional<String> value) {
        return value.filter(text -> !text.isBlank());
    }

    /** Seconds as a {@link Duration}; anything not finite is absent (PlayReport drops ≤ 0). */
    private static Optional<Duration> duration(ProcessedSong processed, ParsedSong parsed) {
        return Optional.ofNullable(processed)
                .map(ProcessedSong::duration)
                .or(() -> Optional.ofNullable(parsed).map(ParsedSong::duration))
                .filter(Double::isFinite)
                .map(seconds -> Duration.ofMillis(Math.round(seconds * 1000)));
    }

    private static Optional<URI> artwork(ParsedSong parsed, SongMetadata metadata) {
        return usableUrl(Optional.ofNullable(parsed).map(ParsedSong::trackArt))
                .or(() -> usableUrl(Optional.ofNullable(metadata).map(SongMetadata::trackArtUrl)));
    }

    private static Optional<URI> usableUrl(Optional<String> candidate) {
        return text(candidate).flatMap(WebScrobblerAdapter::toUri).filter(ArtworkUrls::isAllowed);
    }

    private static Optional<URI> toUri(String text) {
        try {
            return Optional.of(new URI(text.strip()));
        } catch (URISyntaxException e) {
            return Optional.empty(); // not a URL at all: treat like a missing one
        }
    }

    /** The play's start time; null if unknown, which PlayReport rejects. */
    private static Instant startTime(SongMetadata metadata, Long eventTime) {
        Long startSeconds = metadata == null ? null : metadata.startTimestamp();
        if (startSeconds != null && startSeconds > 0) {
            return Instant.ofEpochSecond(startSeconds);
        }
        if (eventTime != null && eventTime > 0) {
            LOG.warn("Play has no start time; using the time the webhook was sent instead");
            return Instant.ofEpochMilli(eventTime);
        }
        return null;
    }
}
