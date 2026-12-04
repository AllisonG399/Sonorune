package com.sonorune.core.application.usecase;

import com.sonorune.core.application.service.PlaybackTracker;
import com.sonorune.core.domain.model.MusicCard;
import com.sonorune.core.domain.model.MusicCard.Song;
import com.sonorune.core.domain.model.MusicCard.State;
import com.sonorune.core.domain.model.MusicCard.Top;
import com.sonorune.core.domain.model.NameKey;
import com.sonorune.core.domain.model.NowPlaying;
import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.ports.ListeningEventRepository;
import com.sonorune.core.ports.RepositoryException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Decides what the GitHub music card shows (ADR 0007), as the original card did:
 *
 * <ul>
 *   <li>If a song is playing (or paused), it is on top, and the list shows the five most recent
 *       plays. If that song has already been saved (Web Scrobbler scrobbles halfway through), the
 *       same play isn't shown twice; an earlier play of the same song is a different play and
 *       stays.
 *   <li>If nothing is live, the most recent play is on top, labelled as the last one played, and
 *       the list shows the five plays before it.
 * </ul>
 *
 * <p>"Playing" uses the playback state's expiry (ADR 0007): a closed tab stops counting as playing
 * once the song's duration has passed.
 */
public final class BuildMusicCard {

    private final ListeningEventRepository history;
    private final PlaybackTracker playback;

    /**
     * Creates the use case.
     *
     * @param history the listening history
     * @param playback what is playing now
     * @throws NullPointerException if an argument is null
     */
    public BuildMusicCard(ListeningEventRepository history, PlaybackTracker playback) {
        this.history = Objects.requireNonNull(history, "history must not be null");
        this.playback = Objects.requireNonNull(playback, "playback must not be null");
    }

    /**
     * Builds the card from the current history and playback state.
     *
     * <p>Blocks while it reads the history: never call it on the JavaFX Application Thread.
     *
     * @return the card; {@link MusicCard#EMPTY} if nothing is playing and nothing was played
     * @throws RepositoryException if the history can't be read
     */
    public MusicCard execute() {
        // One more than the list needs: the newest may be the song on top.
        List<RecentPlay> plays = history.findMostRecent(MusicCard.RECENT_COUNT + 1);
        Optional<NowPlaying> now = playback.current();

        if (now.isPresent()) {
            Song live = Song.of(now.get().song());
            State state = now.get().paused() ? State.PAUSED : State.LISTENING_NOW;
            List<Song> recent =
                    plays.stream()
                            .filter(play -> !isSamePlay(play, live))
                            .limit(MusicCard.RECENT_COUNT)
                            .map(Song::of)
                            .toList();
            return new MusicCard(Optional.of(new Top(live, state)), recent);
        }
        if (plays.isEmpty()) {
            return MusicCard.EMPTY;
        }
        Top latest = new Top(Song.of(plays.get(0)), State.LAST_PLAYED);
        List<Song> recent =
                plays.stream().skip(1).limit(MusicCard.RECENT_COUNT).map(Song::of).toList();
        return new MusicCard(Optional.of(latest), recent);
    }

    /** The same play: same song (by name, as matched everywhere, ADR 0006), same start time. */
    private static boolean isSamePlay(RecentPlay play, Song live) {
        return play.playedAt().equals(live.playedAt())
                && NameKey.of(play.trackTitle()).equals(NameKey.of(live.title()))
                && NameKey.of(play.artistName()).equals(NameKey.of(live.artist()));
    }
}
