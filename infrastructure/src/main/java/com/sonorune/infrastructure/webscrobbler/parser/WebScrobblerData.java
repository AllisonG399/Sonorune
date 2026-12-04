package com.sonorune.infrastructure.webscrobbler.parser;

import java.util.List;
import java.util.Objects;

/**
 * The {@code data} object of a webhook request.
 *
 * @param song the current song, or the first song of a scrobble
 * @param songs for {@code scrobble} only: every play in the request (usually one, identical to
 *     {@code song}); an unmodifiable list without {@code null} entries, or {@code null} if absent
 * @param currentlyPlaying for {@code scrobble} only: {@code false} when Web Scrobbler sends plays
 *     it had cached
 */
public record WebScrobblerData(
        WebScrobblerSong song, List<WebScrobblerSong> songs, Boolean currentlyPlaying) {

    /** Makes {@code songs} unmodifiable and drops {@code null} entries ({@code [null]} in JSON). */
    public WebScrobblerData {
        if (songs != null) {
            songs = List.copyOf(songs.stream().filter(Objects::nonNull).toList());
        }
    }

    /**
     * Returns the songs of a scrobble.
     *
     * <p>Overrides the generated accessor only so SpotBugs can see that no mutable list escapes
     * (EI_EXPOSE_REP): {@code List.copyOf} of an already unmodifiable list returns the same list,
     * so nothing is actually copied.
     *
     * @return the unmodifiable list, or {@code null} if absent
     */
    @Override
    public List<WebScrobblerSong> songs() {
        return songs == null ? null : List.copyOf(songs);
    }
}
