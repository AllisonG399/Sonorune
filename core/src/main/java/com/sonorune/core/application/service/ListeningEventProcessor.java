package com.sonorune.core.application.service;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.Album;
import com.sonorune.core.domain.model.Artist;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.domain.model.Track;
import com.sonorune.core.ports.AlbumRepository;
import com.sonorune.core.ports.ArtistRepository;
import com.sonorune.core.ports.ListeningEventRepository;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.core.ports.TrackRepository;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Records one reported play in the listening history (ADR 0006).
 *
 * <ol>
 *   <li>Find or create the track's artist.
 *   <li>If the play names an album: find or create its owner (the album artist, or the track's
 *       artist), then the album.
 *   <li>Find or create the track, and fill in album, duration, and artwork if the track doesn't
 *       have them yet ("first known value wins"). The track is written only if something changed.
 *   <li>Save the play unless the same play (track and start time) is already stored.
 * </ol>
 *
 * <p>Every step is idempotent, so processing the same report twice is safe. If storage fails
 * halfway, the artist or track created so far is simply reused next time. The steps don't need a
 * transaction.
 *
 * <p>After a new play is saved, every registered {@link PlayListener} is told (Observer pattern).
 *
 * <p>It depends only on the repository ports, never on their JDBC implementations, so it is unit
 * tested with in-memory fakes. Its methods block on storage: never call them on the JavaFX
 * Application Thread.
 */
public final class ListeningEventProcessor {

    private static final Logger LOG = LoggerFactory.getLogger(ListeningEventProcessor.class);

    private final ArtistRepository artists;
    private final AlbumRepository albums;
    private final TrackRepository tracks;
    private final ListeningEventRepository events;
    // Copy-on-write: listeners are added rarely and read on every saved play, from any thread.
    private final List<PlayListener> listeners = new CopyOnWriteArrayList<>();

    /**
     * Creates the processor.
     *
     * @param artists stores artists
     * @param albums stores albums
     * @param tracks stores tracks
     * @param events stores plays
     * @throws NullPointerException if any argument is null
     */
    public ListeningEventProcessor(
            ArtistRepository artists,
            AlbumRepository albums,
            TrackRepository tracks,
            ListeningEventRepository events) {
        this.artists = Objects.requireNonNull(artists, "artists must not be null");
        this.albums = Objects.requireNonNull(albums, "albums must not be null");
        this.tracks = Objects.requireNonNull(tracks, "tracks must not be null");
        this.events = Objects.requireNonNull(events, "events must not be null");
    }

    /**
     * Records a play.
     *
     * @param report the play, already validated by {@link PlayReport}
     * @return {@link PlayOutcome#SAVED} if it was new, {@link PlayOutcome#DUPLICATE} if it was
     *     already stored
     * @throws RepositoryException if storage fails; the play may not have been saved
     * @throws InvalidMetadataException if a repository rejects a name (shouldn't happen for a valid
     *     {@code PlayReport})
     * @throws NullPointerException if {@code report} is null
     */
    public PlayOutcome process(PlayReport report) {
        Objects.requireNonNull(report, "report must not be null");

        Artist artist = artists.findOrCreate(report.artistName());
        Optional<Album> album = report.albumTitle().map(title -> findOrCreateAlbum(report, title));

        Track track = tracks.findOrCreate(report.trackTitle(), artist.id());
        Track filled = fillMissingValues(track, report, album);
        if (!filled.equals(track)) {
            tracks.update(filled);
        }

        boolean saved = events.saveIfAbsent(track.id(), report.playedAt(), report.source());
        if (saved) {
            LOG.info("Saved a play of \"{}\" by {}", track.title(), artist.name());
            notifyListeners(report);
            return PlayOutcome.SAVED;
        }
        LOG.info(
                "Ignored a duplicate of the play of \"{}\" by {} that started at {}",
                track.title(),
                artist.name(),
                report.playedAt());
        return PlayOutcome.DUPLICATE;
    }

    /**
     * Registers a listener to be told about every new play saved from now on.
     *
     * @param listener the listener
     * @throws NullPointerException if {@code listener} is null
     */
    public void addListener(PlayListener listener) {
        listeners.add(Objects.requireNonNull(listener, "listener must not be null"));
    }

    /**
     * Stops telling {@code listener} about new plays. Does nothing if it isn't registered.
     *
     * @param listener the listener
     */
    public void removeListener(PlayListener listener) {
        listeners.remove(listener);
    }

    private void notifyListeners(PlayReport play) {
        for (PlayListener listener : listeners) {
            try {
                listener.playSaved(play);
            } catch (RuntimeException e) {
                // The play is already saved; a failing listener must not change the outcome.
                LOG.error("A play listener failed", e);
            }
        }
    }

    private Album findOrCreateAlbum(PlayReport report, String title) {
        Artist owner = artists.findOrCreate(report.albumOwnerName());
        return albums.findOrCreate(title, owner.id());
    }

    private static Track fillMissingValues(Track track, PlayReport report, Optional<Album> album) {
        Track result = track;
        if (album.isPresent()) {
            result = result.withAlbumIfAbsent(album.get().id());
        }
        if (report.duration().isPresent()) {
            result = result.withDurationIfAbsent(report.duration().get());
        }
        if (report.artworkUrl().isPresent()) {
            result = result.withArtworkUrlIfAbsent(report.artworkUrl().get());
        }
        return result;
    }
}
