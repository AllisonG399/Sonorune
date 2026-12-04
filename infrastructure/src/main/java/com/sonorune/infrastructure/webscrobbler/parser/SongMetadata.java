package com.sonorune.infrastructure.webscrobbler.parser;

/**
 * {@code data.song.metadata}: details Web Scrobbler adds about the play.
 *
 * <p>Web Scrobbler also puts data it looked up on Last.fm here ({@code trackArtUrl}, {@code
 * albumUrl}, and others). Sonorune replaces Last.fm and deliberately ignores all of it.
 *
 * @param startTimestamp when the play started, in epoch <em>seconds</em>; identifies the play (ADR
 *     0006)
 */
public record SongMetadata(Long startTimestamp) {}
