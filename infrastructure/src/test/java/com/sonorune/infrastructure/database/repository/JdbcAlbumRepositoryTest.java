package com.sonorune.infrastructure.database.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.Album;
import com.sonorune.core.domain.model.ArtistId;
import com.sonorune.core.ports.AlbumRepository;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Integration test against a temporary, migrated SQLite database. */
class JdbcAlbumRepositoryTest {

    @TempDir Path tempDir;

    private AlbumRepository albums;
    private ArtistId eminem;
    private ArtistId halsey;

    @BeforeEach
    void setUp() {
        SqliteConnectionFactory database = TestDatabase.migratedIn(tempDir);
        JdbcArtistRepository artists = new JdbcArtistRepository(database);
        eminem = artists.findOrCreate("Eminem").id();
        halsey = artists.findOrCreate("Halsey").id();
        albums = new JdbcAlbumRepository(database);
    }

    @Test
    void createsANewAlbum() {
        Album album = albums.findOrCreate("The Marshall Mathers LP2 (Deluxe)", eminem);

        assertThat(album.title()).isEqualTo("The Marshall Mathers LP2 (Deluxe)");
        assertThat(album.artistId()).isEqualTo(eminem);
    }

    @Test
    void returnsTheSameAlbumForTheSameArtistAndKeepsTheFirstSeenTitle() {
        Album first = albums.findOrCreate("hopeless fountain kingdom", halsey);
        Album again = albums.findOrCreate("Hopeless Fountain Kingdom", halsey);

        assertThat(again).isEqualTo(first);
        assertThat(again.title()).isEqualTo("hopeless fountain kingdom");
    }

    @Test
    void sameTitleByDifferentArtistsIsADifferentAlbum() {
        Album byEminem = albums.findOrCreate("Greatest Hits", eminem);
        Album byHalsey = albums.findOrCreate("Greatest Hits", halsey);

        assertThat(byHalsey.id()).isNotEqualTo(byEminem.id());
    }

    @Test
    void rejectsAMissingTitle() {
        assertThatThrownBy(() -> albums.findOrCreate(" ", eminem))
                .isInstanceOf(InvalidMetadataException.class);
    }

    @Test
    void failsForAnArtistThatDoesNotExist() {
        // The foreign key on album.artist_id refuses it.
        assertThatThrownBy(() -> albums.findOrCreate("Fear", ArtistId.of(999)))
                .isInstanceOf(RepositoryException.class);
    }

    @Test
    void wrapsStorageFailures() {
        AlbumRepository broken = new JdbcAlbumRepository(TestDatabase.broken(tempDir));

        assertThatThrownBy(() -> broken.findOrCreate("Fear", eminem))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("album");
    }
}
