package com.sonorune.infrastructure.webscrobbler.parser;

/**
 * {@code data.song.metadata}: details Web Scrobbler adds about the play.
 *
 * @param startTimestamp when the play started, in epoch <em>seconds</em>; identifies the play (ADR
 *     0006)
 * @param trackArtUrl Last.fm artwork (300×300), often absent
 */
public record SongMetadata(Long startTimestamp, String trackArtUrl) {}
