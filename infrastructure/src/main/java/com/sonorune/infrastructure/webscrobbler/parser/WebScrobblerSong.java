package com.sonorune.infrastructure.webscrobbler.parser;

/**
 * One song in a webhook request.
 *
 * <p>{@code parsed} holds what Web Scrobbler read from the page; {@code processed} holds the same
 * values after its corrections. The adapter prefers {@code processed} and falls back to {@code
 * parsed} (see the field-mapping table in {@code docs/integrations/web-scrobbler.md}).
 *
 * @param parsed values read from the page
 * @param processed values after Web Scrobbler's corrections
 * @param metadata the play's start time and Last.fm artwork
 * @param connector the site the song was played on
 */
public record WebScrobblerSong(
        ParsedSong parsed,
        ProcessedSong processed,
        SongMetadata metadata,
        SongConnector connector) {}
