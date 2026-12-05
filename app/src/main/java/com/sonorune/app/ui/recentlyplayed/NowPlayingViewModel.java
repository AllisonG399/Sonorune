package com.sonorune.app.ui.recentlyplayed;

import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.core.application.usecase.GetNowPlaying;
import com.sonorune.core.domain.model.NowPlaying;
import com.sonorune.core.domain.model.PlayReport;
import java.net.URI;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.ObservableList;

/**
 * The state of the now-playing panel at the top of the window (ADR 0011): the song playing right
 * now, or, when nothing is live, the latest play from the "Recently played" list.
 *
 * <p>Call {@link #refresh()} regularly, about once a second, from a timer on the JavaFX Application
 * Thread. It only reads memory, so that is cheap, and it is how a song that has stopped (Web
 * Scrobbler says nothing when a tab closes) gives way to the last played song once its playback
 * state expires. Covers are loaded in the background, once per song, not on every refresh.
 */
public final class NowPlayingViewModel {

    /** What the panel shows. */
    public enum State {
        /** A song is playing. */
        PLAYING,
        /** A song is paused. */
        PAUSED,
        /** Nothing is live; the latest play is shown. */
        LAST_PLAYED,
        /** Nothing is live and nothing has been played: the panel is hidden. */
        NOTHING
    }

    static final String PLAYING_LABEL = "Listening now";
    static final String PAUSED_LABEL = "Paused";
    static final String LAST_PLAYED_LABEL = "Last played · ";

    private final GetNowPlaying getNowPlaying;
    private final ObservableList<RecentPlayRow> recentPlays;
    private final Function<URI, Optional<Path>> coverLookup;
    private final BackgroundRunner coverLoader;

    private final ReadOnlyObjectWrapper<State> state = new ReadOnlyObjectWrapper<>(State.NOTHING);
    private final ReadOnlyStringWrapper label = new ReadOnlyStringWrapper("");
    private final ReadOnlyStringWrapper title = new ReadOnlyStringWrapper("");
    private final ReadOnlyStringWrapper subtitle = new ReadOnlyStringWrapper("");
    private final ReadOnlyObjectWrapper<Path> cover = new ReadOnlyObjectWrapper<>();

    /** The live song or recent play being shown, to notice when it changes; null for nothing. */
    private Object shown;

    /**
     * Creates the view model, showing nothing until the first {@link #refresh()}.
     *
     * @param getNowPlaying reads what is playing now
     * @param recentPlays the "Recently played" rows, newest first; the first one is shown when
     *     nothing is live
     * @param coverLookup returns the cached cover file for an artwork URL, downloading it if
     *     needed; may block. In the app, {@code ArtworkService::artworkFor}.
     * @param coverLoader runs the cover lookups
     * @throws NullPointerException if an argument is null
     */
    public NowPlayingViewModel(
            GetNowPlaying getNowPlaying,
            ObservableList<RecentPlayRow> recentPlays,
            Function<URI, Optional<Path>> coverLookup,
            BackgroundRunner coverLoader) {
        this.getNowPlaying = Objects.requireNonNull(getNowPlaying, "use case must not be null");
        this.recentPlays = Objects.requireNonNull(recentPlays, "recent plays must not be null");
        this.coverLookup = Objects.requireNonNull(coverLookup, "cover lookup must not be null");
        this.coverLoader = Objects.requireNonNull(coverLoader, "cover loader must not be null");
    }

    /** Shows what is playing now, or the latest play if nothing is live. */
    public void refresh() {
        Optional<NowPlaying> now = getNowPlaying.execute();
        if (now.isPresent()) {
            showLive(now.get());
        } else if (!recentPlays.isEmpty()) {
            showLastPlayed(recentPlays.get(0));
        } else {
            showNothing();
        }
    }

    /** What the panel shows; the view hides the panel for {@link State#NOTHING}. */
    public ReadOnlyObjectProperty<State> stateProperty() {
        return state.getReadOnlyProperty();
    }

    /** "Listening now", "Paused", or "Last played · 3 min ago". */
    public ReadOnlyStringProperty labelProperty() {
        return label.getReadOnlyProperty();
    }

    /** The song title. */
    public ReadOnlyStringProperty titleProperty() {
        return title.getReadOnlyProperty();
    }

    /** "Artist · Album", or just the artist when the album isn't known. */
    public ReadOnlyStringProperty subtitleProperty() {
        return subtitle.getReadOnlyProperty();
    }

    /** The cover image file, or null for the drawn placeholder. */
    public ReadOnlyObjectProperty<Path> coverProperty() {
        return cover.getReadOnlyProperty();
    }

    private void showLive(NowPlaying now) {
        PlayReport song = now.song();
        LiveSong live =
                new LiveSong(
                        song.trackTitle(), song.artistName(), song.albumTitle(), song.artworkUrl());
        if (!live.equals(shown)) {
            switchTo(live);
            title.set(live.title());
            subtitle.set(RecentPlayRow.subtitle(live.artist(), live.album()));
            live.artworkUrl().ifPresent(url -> loadCover(live, url));
        }
        state.set(now.paused() ? State.PAUSED : State.PLAYING);
        label.set(now.paused() ? PAUSED_LABEL : PLAYING_LABEL);
    }

    private void showLastPlayed(RecentPlayRow row) {
        if (row != shown) {
            switchTo(row);
            title.set(row.title());
            subtitle.set(row.subtitle());
            // The row already loads its cover and keeps its time up to date: follow it.
            cover.bind(row.coverProperty());
            label.bind(Bindings.concat(LAST_PLAYED_LABEL, row.timeProperty()));
        }
        state.set(State.LAST_PLAYED);
    }

    private void showNothing() {
        if (shown != null) {
            switchTo(null);
            title.set("");
            subtitle.set("");
        }
        state.set(State.NOTHING);
    }

    private void switchTo(Object next) {
        cover.unbind();
        label.unbind();
        cover.set(null);
        label.set("");
        shown = next;
    }

    private void loadCover(LiveSong song, URI url) {
        coverLoader.run(
                "Loading the now-playing cover",
                () -> coverLookup.apply(url),
                file -> {
                    if (song.equals(shown)) { // the song may have changed meanwhile
                        file.ifPresent(cover::set);
                    }
                },
                failure -> {
                    // Already logged; the panel keeps its placeholder.
                });
    }

    /**
     * What identifies the live song on screen. A {@code paused} or {@code resumedplaying} event for
     * the same song changes none of these, so it doesn't reload the cover.
     */
    private record LiveSong(
            String title, String artist, Optional<String> album, Optional<URI> artworkUrl) {}
}
