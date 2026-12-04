package com.sonorune.app.ui.recentlyplayed;

import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.core.application.usecase.GetRecentPlays;
import com.sonorune.core.domain.model.RecentPlay;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * The state of the "Recently played" list (ADR 0011): the five most recent plays with their covers,
 * or a designed loading, empty, or error message.
 *
 * <p>MVVM: the view binds to these properties and decides nothing itself. Slow work, reading the
 * history and loading covers, runs on background workers through {@link BackgroundRunner}; every
 * method here, and every change to the properties, happens on the JavaFX Application Thread.
 *
 * <p>Covers are loaded on a separate worker from the list, so a slow cover download (up to the
 * artwork timeout, for a play saved before covers were cached) never delays the list.
 */
public final class RecentlyPlayedViewModel {

    /** What the list area shows. */
    public enum State {
        /** The first load hasn't finished yet. */
        LOADING,
        /** Nothing has been played yet. */
        EMPTY,
        /** The history couldn't be read. */
        ERROR,
        /** The plays are shown. */
        CONTENT
    }

    static final String LOADING_MESSAGE = "Loading…";
    static final String EMPTY_MESSAGE =
            "Nothing played yet. Start a song on YouTube Music; it appears here once it's halfway"
                    + " through.";
    static final String ERROR_MESSAGE =
            "Couldn't read your listening history. Try restarting Sonorune; if it keeps"
                    + " happening, Settings → Open log folder has the details.";

    private final GetRecentPlays getRecentPlays;
    private final Function<URI, Optional<Path>> coverLookup;
    private final BackgroundRunner listLoader;
    private final BackgroundRunner coverLoader;
    private final RelativeTimeFormatter times;

    private final ReadOnlyObjectWrapper<State> state = new ReadOnlyObjectWrapper<>(State.LOADING);
    private String databaseProblem; // what to show while the history can't be used (ADR 0016)
    private final ReadOnlyStringWrapper message = new ReadOnlyStringWrapper(LOADING_MESSAGE);
    private final ObservableList<RecentPlayRow> rows = FXCollections.observableArrayList();
    // One wrapper for the view model's lifetime: it follows `rows` through a weak listener, so a
    // wrapper created per call could be garbage-collected and silently stop updating the view.
    private final ObservableList<RecentPlayRow> readOnlyRows =
            FXCollections.unmodifiableObservableList(rows);

    /**
     * Creates the view model, in the loading state. Call {@link #reload()} to load the list.
     *
     * @param getRecentPlays reads the most recent plays
     * @param coverLookup returns the cached cover file for an artwork URL, downloading it if
     *     needed; may block. In the app, {@code ArtworkService::artworkFor}.
     * @param listLoader runs the history reads; a single-thread worker keeps reloads in order
     * @param coverLoader runs the cover lookups
     * @param times describes when each song was played
     * @throws NullPointerException if an argument is null
     */
    public RecentlyPlayedViewModel(
            GetRecentPlays getRecentPlays,
            Function<URI, Optional<Path>> coverLookup,
            BackgroundRunner listLoader,
            BackgroundRunner coverLoader,
            RelativeTimeFormatter times) {
        this.getRecentPlays = Objects.requireNonNull(getRecentPlays, "use case must not be null");
        this.coverLookup = Objects.requireNonNull(coverLookup, "cover lookup must not be null");
        this.listLoader = Objects.requireNonNull(listLoader, "list loader must not be null");
        this.coverLoader = Objects.requireNonNull(coverLoader, "cover loader must not be null");
        this.times = Objects.requireNonNull(times, "time formatter must not be null");
    }

    /**
     * Loads the list again in the background, for example after a new play was saved.
     *
     * <p>The current list stays on screen until the new one arrives, so a reload never flickers
     * through "Loading…".
     */
    public void reload() {
        if (databaseProblem != null) {
            showDatabaseProblem(databaseProblem); // reading would fail anyway
            return;
        }
        listLoader.run("Loading recent plays", getRecentPlays::execute, this::show, this::fail);
    }

    /**
     * Shows that the listening history can't be used, instead of the list, until {@link
     * #clearDatabaseProblem()} (ADR 0016). More specific than the general error.
     *
     * @param message what is wrong and what to do
     * @throws NullPointerException if {@code message} is null
     */
    public void showDatabaseProblem(String message) {
        databaseProblem = Objects.requireNonNull(message, "message must not be null");
        rows.clear();
        state.set(State.ERROR);
        this.message.set(message);
    }

    /** The history can be used again: loads the list. */
    public void clearDatabaseProblem() {
        if (databaseProblem == null) {
            return;
        }
        databaseProblem = null;
        reload();
    }

    /** Updates the "3 min ago" texts to the current time; reads nothing from storage. */
    public void refreshTimes() {
        for (RecentPlayRow row : rows) {
            row.showTime(times.format(row.playedAt()));
        }
    }

    /** What the list area shows. */
    public ReadOnlyObjectProperty<State> stateProperty() {
        return state.getReadOnlyProperty();
    }

    /** The text to show instead of the list; empty when the list is shown. */
    public ReadOnlyStringProperty messageProperty() {
        return message.getReadOnlyProperty();
    }

    /**
     * The plays, newest first; empty unless the state is {@link State#CONTENT}. A read-only view
     * that follows every change; always the same list, so the view can listen to it once.
     */
    public ObservableList<RecentPlayRow> rows() {
        return readOnlyRows;
    }

    private void show(List<RecentPlay> plays) {
        List<RecentPlayRow> loaded =
                plays.stream()
                        .map(play -> new RecentPlayRow(play, times.format(play.playedAt())))
                        .toList();
        rows.setAll(loaded);
        if (loaded.isEmpty()) {
            state.set(State.EMPTY);
            message.set(EMPTY_MESSAGE);
        } else {
            state.set(State.CONTENT);
            message.set("");
        }
        loaded.forEach(this::loadCover);
    }

    private void fail(Exception failure) {
        if (databaseProblem != null) {
            showDatabaseProblem(databaseProblem);
            return;
        }
        // Already logged by the runner. The old list is cleared: showing it next to the error
        // would suggest it is up to date.
        rows.clear();
        state.set(State.ERROR);
        message.set(ERROR_MESSAGE);
    }

    private void loadCover(RecentPlayRow row) {
        row.artworkUrl()
                .ifPresent(
                        url ->
                                coverLoader.run(
                                        "Loading a cover",
                                        () -> coverLookup.apply(url),
                                        cover -> cover.ifPresent(row::showCover),
                                        failure -> {
                                            // Already logged; the row keeps its placeholder.
                                        }));
    }
}
