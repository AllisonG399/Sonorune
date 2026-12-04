package com.sonorune.infrastructure.webscrobbler.parser;

/**
 * {@code data.song.processed}: song values after Web Scrobbler's corrections. Casing can differ
 * from {@link ParsedSong} ("Bad At Love" vs "Bad at Love").
 *
 * @param track the track title
 * @param artist the artist credit
 * @param album the album title
 * @param albumArtist the album artist
 * @param duration the length in seconds, or {@code null} if unknown
 */
public record ProcessedSong(
        String track, String artist, String album, String albumArtist, Double duration) {}
