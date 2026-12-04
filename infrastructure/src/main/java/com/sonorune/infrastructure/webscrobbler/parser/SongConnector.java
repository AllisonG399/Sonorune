package com.sonorune.infrastructure.webscrobbler.parser;

/**
 * {@code data.song.connector}: the Web Scrobbler connector (site) the song was played on. The
 * wiki's top-level {@code connectorLabel} doesn't exist in Web Scrobbler 3.24.0; this object does.
 *
 * @param id a stable identifier, for example {@code youtube-music}; stored as the play's source
 * @param label a display name, for example {@code YouTube Music}
 */
public record SongConnector(String id, String label) {}
