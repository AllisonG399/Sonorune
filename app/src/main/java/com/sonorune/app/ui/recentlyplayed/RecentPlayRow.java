package com.sonorune.app.ui.recentlyplayed;

import com.sonorune.core.domain.model.RecentPlay;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

/**
 * One row of the "recently played" list, ready to display: the title, an "Artist · Album" line,
 * when it was played, and the cover once it has been loaded.
 *
 * <p>The time and the cover change after the row is created, so they are properties the view binds
 * to. Like every bound property, they change only on the JavaFX Application Thread.
 */
public final class RecentPlayRow {

    static final String SEPARATOR = " · ";

    private final String title;
    private final String subtitle;
    private final Instant playedAt;
    private final Optional<URI> artworkUrl;
    private final ReadOnlyStringWrapper time;
    private final ReadOnlyObjectWrapper<Path> cover = new ReadOnlyObjectWrapper<>();

    RecentPlayRow(RecentPlay play, String time) {
        Objects.requireNonNull(play, "play must not be null");
        this.title = play.trackTitle();
        this.subtitle = subtitle(play.artistName(), play.albumTitle());
        this.playedAt = play.playedAt();
        this.artworkUrl = play.artworkUrl();
        this.time =
                new ReadOnlyStringWrapper(Objects.requireNonNull(time, "time must not be null"));
    }

    /** The song title. */
    public String title() {
        return title;
    }

    /** "Artist · Album", or just the artist when the album isn't known. */
    public String subtitle() {
        return subtitle;
    }

    /** When the play started, as text such as "3 min ago"; updated as time passes. */
    public ReadOnlyStringProperty timeProperty() {
        return time.getReadOnlyProperty();
    }

    /**
     * The cover image file, or null until it has been loaded or if there is none: the view then
     * draws the placeholder. A file path rather than an image, so the view decides the size to
     * decode it at.
     */
    public ReadOnlyObjectProperty<Path> coverProperty() {
        return cover.getReadOnlyProperty();
    }

    /** "Artist · Album", or just the artist when the album isn't known. */
    static String subtitle(String artistName, Optional<String> albumTitle) {
        return albumTitle.map(album -> artistName + SEPARATOR + album).orElse(artistName);
    }

    Instant playedAt() {
        return playedAt;
    }

    Optional<URI> artworkUrl() {
        return artworkUrl;
    }

    void showTime(String text) {
        time.set(Objects.requireNonNull(text, "time must not be null"));
    }

    void showCover(Path file) {
        cover.set(Objects.requireNonNull(file, "cover file must not be null"));
    }
}
