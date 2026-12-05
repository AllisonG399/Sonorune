package com.sonorune.core.application.service;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.Album;
import com.sonorune.core.domain.model.AlbumId;
import com.sonorune.core.domain.model.Artist;
import com.sonorune.core.domain.model.ArtistId;
import com.sonorune.core.domain.model.NameKey;
import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.domain.model.Track;
import com.sonorune.core.domain.model.TrackId;
import com.sonorune.core.ports.AlbumRepository;
import com.sonorune.core.ports.ArtistRepository;
import com.sonorune.core.ports.ListeningEventRepository;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.core.ports.TrackRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * In-memory fakes of the four repository ports, following the same contracts as the JDBC versions
 * (names matched by {@link NameKey}, first-seen text kept, duplicates ignored). They let the
 * processor be tested without a database: the payoff of depending on ports (ADR 0001, ADR 0006).
 */
final class InMemoryRepositories {

    final FakeArtists artists = new FakeArtists();
    final FakeAlbums albums = new FakeAlbums();
    final FakeTracks tracks = new FakeTracks();
    final FakeEvents events = new FakeEvents();

    ListeningEventProcessor processor() {
        return new ListeningEventProcessor(artists, albums, tracks, events);
    }

    static final class FakeArtists implements ArtistRepository {
        final Map<NameKey, Artist> byKey = new LinkedHashMap<>();
        String rejectedName; // a name this fake refuses, as a broken repository might

        @Override
        public Artist findOrCreate(String name) {
            if (name.equals(rejectedName)) {
                throw new InvalidMetadataException("rejected artist name (simulated)");
            }
            return byKey.computeIfAbsent(
                    NameKey.of(name), key -> new Artist(ArtistId.of(byKey.size() + 1L), name));
        }
    }

    static final class FakeAlbums implements AlbumRepository {
        final Map<String, Album> byIdentity = new LinkedHashMap<>();

        @Override
        public Album findOrCreate(String title, ArtistId artistId) {
            String identity = artistId.value() + "|" + NameKey.of(title).value();
            return byIdentity.computeIfAbsent(
                    identity,
                    key -> new Album(AlbumId.of(byIdentity.size() + 1L), title, artistId));
        }
    }

    static final class FakeTracks implements TrackRepository {
        final Map<String, Track> byIdentity = new LinkedHashMap<>();
        int updates;

        @Override
        public Track findOrCreate(String title, ArtistId artistId) {
            return byIdentity.computeIfAbsent(
                    identity(title, artistId),
                    key -> Track.of(TrackId.of(byIdentity.size() + 1L), title, artistId));
        }

        @Override
        public void update(Track track) {
            byIdentity.put(identity(track.title(), track.artistId()), track);
            updates++;
        }

        Track only() {
            if (byIdentity.size() != 1) {
                throw new AssertionError("expected exactly one track, found " + byIdentity.size());
            }
            return byIdentity.values().iterator().next();
        }

        private static String identity(String title, ArtistId artistId) {
            return artistId.value() + "|" + NameKey.of(title).value();
        }
    }

    record SavedPlay(TrackId trackId, Instant playedAt, Optional<String> source) {}

    static final class FakeEvents implements ListeningEventRepository {
        final List<SavedPlay> saved = new ArrayList<>();
        boolean failNextSave;
        boolean failAllSaves; // the history stays unavailable until set back to false
        int failOnceThisManyAreSaved = -1; // -1: never; otherwise fail from then on

        @Override
        public boolean saveIfAbsent(TrackId trackId, Instant playedAt, Optional<String> source) {
            if (failNextSave
                    || failAllSaves
                    || (failOnceThisManyAreSaved >= 0
                            && saved.size() >= failOnceThisManyAreSaved)) {
                failNextSave = false;
                throw new RepositoryException("disk full (simulated)");
            }
            boolean duplicate =
                    saved.stream()
                            .anyMatch(
                                    play ->
                                            play.trackId().equals(trackId)
                                                    && play.playedAt().equals(playedAt));
            if (duplicate) {
                return false;
            }
            saved.add(new SavedPlay(trackId, playedAt, source));
            return true;
        }

        @Override
        public List<RecentPlay> findMostRecent(int limit) {
            throw new UnsupportedOperationException("not used by the processor");
        }
    }
}
