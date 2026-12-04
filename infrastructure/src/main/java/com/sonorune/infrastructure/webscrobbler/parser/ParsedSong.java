package com.sonorune.infrastructure.webscrobbler.parser;

/**
 * {@code data.song.parsed}: song values as Web Scrobbler read them from the page.
 *
 * @param track the track title
 * @param artist the artist credit
 * @param album the album title
 * @param albumArtist the album artist (always {@code null} on YouTube Music)
 * @param duration the length in seconds (always {@code null} on YouTube Music)
 * @param uniqueID the site's ID for the track (the YouTube video ID); unreliable during track
 *     changes, so it is never used for identity
 * @param trackArt the artwork URL from the page (YouTube, 544×544)
 */
public record ParsedSong(
        String track,
        String artist,
        String album,
        String albumArtist,
        Double duration,
        String uniqueID,
        String trackArt) {}
