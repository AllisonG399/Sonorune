package com.sonorune.core.domain.model;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * What the GitHub music card shows (ADR 0007): the song on top and up to five recent plays below.
 *
 * <p>A read model: it says <em>what</em> to show, not how it looks. Rendering it (the SVG, its
 * colors, the embedded covers) is the renderer's job.
 *
 * @param top the song on top, or empty when nothing has been played yet
 * @param recent up to {@value #RECENT_COUNT} plays, newest first, without the song on top
 */
public record MusicCard(Optional<Top> top, List<Song> recent) {

    /** How many plays the list shows. */
    public static final int RECENT_COUNT = 5;

    /** An empty card: nothing playing and nothing played yet. */
    public static final MusicCard EMPTY = new MusicCard(Optional.empty(), List.of());

    /**
     * Validates the card and copies the list.
     *
     * @throws NullPointerException if an argument is null
     * @throws IllegalArgumentException if {@code recent} has more than {@value #RECENT_COUNT} songs
     */
    public MusicCard {
        Objects.requireNonNull(top, "top must not be null; use Optional.empty()");
        recent = List.copyOf(Objects.requireNonNull(recent, "recent must not be null"));
        if (recent.size() > RECENT_COUNT) {
            throw new IllegalArgumentException(
                    "a card shows at most " + RECENT_COUNT + " recent plays, not " + recent.size());
        }
    }

    /** Whether the song on top is playing now, paused, or just the latest play. */
    public enum State {
        /** Playing right now. */
        LISTENING_NOW,
        /** Playing, but paused. */
        PAUSED,
        /** Nothing is live; this is the most recent play. */
        LAST_PLAYED
    }

    /**
     * The song on top of the card.
     *
     * @param song the song
     * @param state whether it is playing now, paused, or the latest play
     */
    public record Top(Song song, State state) {

        /**
         * Validates the top song.
         *
         * @throws NullPointerException if an argument is null
         */
        public Top {
            Objects.requireNonNull(song, "song must not be null");
            Objects.requireNonNull(state, "state must not be null");
        }
    }

    /**
     * One song on the card.
     *
     * @param title the song title
     * @param artist the artist
     * @param album the album, if known
     * @param artworkUrl the cover's URL, if known; the renderer embeds the cached cover
     * @param playedAt when the play started
     */
    public record Song(
            String title,
            String artist,
            Optional<String> album,
            Optional<URI> artworkUrl,
            Instant playedAt) {

        /**
         * Validates the song.
         *
         * @throws NullPointerException if an argument is null
         */
        public Song {
            Objects.requireNonNull(title, "title must not be null");
            Objects.requireNonNull(artist, "artist must not be null");
            Objects.requireNonNull(album, "album must not be null; use Optional.empty()");
            Objects.requireNonNull(
                    artworkUrl, "artwork url must not be null; use Optional.empty()");
            Objects.requireNonNull(playedAt, "played at must not be null");
        }

        /**
         * The song of a saved play.
         *
         * @param play a row of the listening history
         * @return the song
         */
        public static Song of(RecentPlay play) {
            return new Song(
                    play.trackTitle(),
                    play.artistName(),
                    play.albumTitle(),
                    play.artworkUrl(),
                    play.playedAt());
        }

        /**
         * The song that is playing now.
         *
         * @param play the play as reported by the browser
         * @return the song
         */
        public static Song of(PlayReport play) {
            return new Song(
                    play.trackTitle(),
                    play.artistName(),
                    play.albumTitle(),
                    play.artworkUrl(),
                    play.playedAt());
        }
    }
}
