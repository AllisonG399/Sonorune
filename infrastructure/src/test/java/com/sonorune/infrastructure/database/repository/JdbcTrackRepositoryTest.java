package com.sonorune.infrastructure.database.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.AlbumId;
import com.sonorune.core.domain.model.ArtistId;
import com.sonorune.core.domain.model.Track;
import com.sonorune.core.domain.model.TrackId;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.core.ports.TrackRepository;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Integration test against a temporary, migrated SQLite database. */
class JdbcTrackRepositoryTest {

    private static final URI ARTWORK =
            URI.create("https://yt3.googleusercontent.com/example=w544-h544-l90-rj");

    @TempDir Path tempDir;

    private TrackRepository tracks;
    private ArtistId eminem;
    private AlbumId lp2Deluxe;
    private AlbumId lp2;

    @BeforeEach
    void setUp() {
        SqliteConnectionFactory database = TestDatabase.migratedIn(tempDir);
        eminem = new JdbcArtistRepository(database).findOrCreate("Eminem").id();
        JdbcAlbumRepository albums = new JdbcAlbumRepository(database);
        lp2Deluxe = albums.findOrCreate("The Marshall Mathers LP2 (Deluxe)", eminem).id();
        lp2 = albums.findOrCreate("The Marshall Mathers LP2", eminem).id();
        tracks = new JdbcTrackRepository(database);
    }

    @Test
    void createsANewTrackWithNothingOptionalKnown() {
        Track track = tracks.findOrCreate("The Monster", eminem);

        assertThat(track.title()).isEqualTo("The Monster");
        assertThat(track.artistId()).isEqualTo(eminem);
        assertThat(track.albumId()).isEmpty();
        assertThat(track.duration()).isEmpty();
        assertThat(track.artworkUrl()).isEmpty();
    }

    @Test
    void returnsTheSameTrackForMatchingTitlesAndKeepsTheFirstSeenTitle() {
        Track first = tracks.findOrCreate("Bad At Love", eminem);
        Track again = tracks.findOrCreate("Bad at Love", eminem);

        assertThat(again).isEqualTo(first);
        assertThat(again.title()).isEqualTo("Bad At Love");
    }

    @Test
    void updateStoresTheOptionalValues() {
        Track created = tracks.findOrCreate("The Monster", eminem);
        Track filled =
                new Track(
                        created.id(),
                        created.title(),
                        created.artistId(),
                        Optional.of(lp2Deluxe),
                        Optional.of(Duration.ofSeconds(250)),
                        Optional.of(ARTWORK));

        tracks.update(filled);

        assertThat(tracks.findOrCreate("The Monster", eminem)).isEqualTo(filled);
    }

    @Test
    void theAlbumIsNotPartOfTheIdentity() {
        // Real data: "The Monster" arrived with two different albums.
        Track track = tracks.findOrCreate("The Monster", eminem);
        tracks.update(track.withAlbumIfAbsent(lp2Deluxe));

        Track again = tracks.findOrCreate("The Monster", eminem);
        tracks.update(again.withAlbumIfAbsent(lp2)); // first album wins, so nothing changes

        Track stored = tracks.findOrCreate("The Monster", eminem);
        assertThat(stored.id()).isEqualTo(track.id()); // still one track
        assertThat(stored.albumId()).contains(lp2Deluxe);
    }

    @Test
    void updateCanStoreAbsentValues() {
        Track created = tracks.findOrCreate("Tempo", eminem);

        tracks.update(created);

        assertThat(tracks.findOrCreate("Tempo", eminem)).isEqualTo(created);
    }

    @Test
    void updateFailsForATrackThatDoesNotExist() {
        Track missing = Track.of(TrackId.of(999), "Ghost", eminem);

        assertThatThrownBy(() -> tracks.update(missing))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("does not exist");
    }

    @Test
    void rejectsAMissingTitle() {
        assertThatThrownBy(() -> tracks.findOrCreate("", eminem))
                .isInstanceOf(InvalidMetadataException.class);
    }

    @Test
    void failsForAnArtistThatDoesNotExist() {
        assertThatThrownBy(() -> tracks.findOrCreate("Tempo", ArtistId.of(999)))
                .isInstanceOf(RepositoryException.class);
    }

    @Test
    void wrapsStorageFailures() {
        TrackRepository broken = new JdbcTrackRepository(TestDatabase.broken(tempDir));

        assertThatThrownBy(() -> broken.findOrCreate("Tempo", eminem))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("track");
    }
}
