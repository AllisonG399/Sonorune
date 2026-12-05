package com.sonorune.infrastructure.database.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.Artist;
import com.sonorune.core.ports.ArtistRepository;
import com.sonorune.core.ports.RepositoryException;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Integration test against a temporary, migrated SQLite database. */
class JdbcArtistRepositoryTest {

    @TempDir Path tempDir;

    // Declared as the port type: the test checks the contract that core relies on.
    private ArtistRepository artists;

    @BeforeEach
    void setUp() {
        artists = new JdbcArtistRepository(TestDatabase.migratedIn(tempDir));
    }

    @Test
    void createsANewArtist() {
        Artist artist = artists.findOrCreate("Halsey");

        assertThat(artist.name()).isEqualTo("Halsey");
        assertThat(artist.id().value()).isPositive();
    }

    @Test
    void returnsTheSameArtistForMatchingNamesAndKeepsTheFirstSeenName() {
        Artist first = artists.findOrCreate("Halsey");
        Artist again = artists.findOrCreate("  HALSEY ");

        assertThat(again).isEqualTo(first); // same id and same (first-seen) name
        assertThat(again.name()).isEqualTo("Halsey");
    }

    @Test
    void matchesComposedAndDecomposedAccents() {
        Artist composed = artists.findOrCreate("ADÉLA");
        Artist decomposed = artists.findOrCreate("ADÉLA");

        assertThat(decomposed.id()).isEqualTo(composed.id());
    }

    @Test
    void createsDifferentArtistsForDifferentNames() {
        Artist halsey = artists.findOrCreate("Halsey");
        Artist credit = artists.findOrCreate("NF & mgk");

        assertThat(credit.id()).isNotEqualTo(halsey.id());
        assertThat(credit.name()).isEqualTo("NF & mgk"); // a credit is one artist, never split
    }

    @Test
    void storesTheNameStripped() {
        assertThat(artists.findOrCreate("  Lizzo  ").name()).isEqualTo("Lizzo");
    }

    @Test
    void treatsSqlInNamesAsPlainText() {
        // Prepared statements: the value is never pasted into the SQL.
        String hostile = "Robert'); DROP TABLE artist;--";

        assertThat(artists.findOrCreate(hostile).name()).isEqualTo(hostile);
        assertThat(artists.findOrCreate("Halsey").name()).isEqualTo("Halsey"); // table still there
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsMissingNames(String name) {
        assertThatThrownBy(() -> artists.findOrCreate(name))
                .isInstanceOf(InvalidMetadataException.class);
    }

    @Test
    void wrapsStorageFailures() {
        ArtistRepository broken = new JdbcArtistRepository(TestDatabase.broken(tempDir));

        assertThatThrownBy(() -> broken.findOrCreate("Halsey"))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("artist");
    }
}
