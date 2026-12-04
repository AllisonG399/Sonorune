package com.sonorune.core.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.Album;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.domain.model.Track;
import com.sonorune.core.ports.RepositoryException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Unit tests with in-memory fakes: no database, no files, no threads. */
class ListeningEventProcessorTest {

    // Real start times from the spike ("I'm not Pretty" played twice).
    private static final Instant FIRST_PLAY = Instant.ofEpochSecond(1_796_318_556L);
    private static final Instant REPEAT_PLAY = Instant.ofEpochSecond(1_796_318_676L);
    private static final URI ARTWORK =
            URI.create("https://yt3.googleusercontent.com/example=w544-h544-l90-rj");

    private final InMemoryRepositories repositories = new InMemoryRepositories();
    private final ListeningEventProcessor processor = repositories.processor();

    // --- saving and dedup ---

    @Test
    void savesANewPlay() {
        PlayOutcome outcome = processor.process(play("Tempo", "Lizzo", FIRST_PLAY));

        assertThat(outcome).isEqualTo(PlayOutcome.SAVED);
        assertThat(repositories.events.saved).hasSize(1);
        assertThat(repositories.events.saved.get(0).playedAt()).isEqualTo(FIRST_PLAY);
        assertThat(repositories.events.saved.get(0).source()).contains("youtube-music");
    }

    @Test
    void ignoresADuplicateDeliveryOfTheSamePlay() {
        processor.process(play("Tempo", "Lizzo", FIRST_PLAY));

        PlayOutcome outcome = processor.process(play("Tempo", "Lizzo", FIRST_PLAY));

        assertThat(outcome).isEqualTo(PlayOutcome.DUPLICATE);
        assertThat(repositories.events.saved).hasSize(1);
    }

    @Test
    void savesARepeatPlayAsANewEventOfTheSameTrack() {
        processor.process(play("I'm not Pretty", "Jessia", FIRST_PLAY));

        PlayOutcome outcome = processor.process(play("I'm not Pretty", "Jessia", REPEAT_PLAY));

        assertThat(outcome).isEqualTo(PlayOutcome.SAVED);
        assertThat(repositories.events.saved).hasSize(2);
        assertThat(repositories.tracks.byIdentity).hasSize(1); // 1 track, 2 plays
    }

    @Test
    void matchesNamesCaseInsensitivelyAndKeepsTheFirstSeenText() {
        processor.process(play("Bad At Love", "Halsey", FIRST_PLAY));
        processor.process(play("Bad at Love", "HALSEY", REPEAT_PLAY));

        assertThat(repositories.artists.byKey).hasSize(1);
        assertThat(repositories.tracks.only().title()).isEqualTo("Bad At Love");
    }

    // --- albums ---

    @Test
    void givesTheAlbumToTheTrackArtistWhenNoAlbumArtistIsKnown() {
        processor.process(
                withAlbum("The Monster", "Eminem", "The Marshall Mathers LP2 (Deluxe)", null));

        Album album = repositories.albums.byIdentity.values().iterator().next();
        assertThat(album.title()).isEqualTo("The Marshall Mathers LP2 (Deluxe)");
        assertThat(album.artistId()).isEqualTo(repositories.tracks.only().artistId());
        assertThat(repositories.tracks.only().albumId()).contains(album.id());
    }

    @Test
    void givesTheAlbumToTheAlbumArtistWhenKnown() {
        processor.process(
                withAlbum("Rap God", "Eminem feat. Someone", "The Marshall Mathers LP2", "Eminem"));

        assertThat(repositories.artists.byKey).hasSize(2); // the credit and the album artist
        Album album = repositories.albums.byIdentity.values().iterator().next();
        assertThat(album.artistId()).isNotEqualTo(repositories.tracks.only().artistId());
    }

    @Test
    void keepsTheFirstAlbumATrackIsSeenWith() {
        // Real data: "The Monster" arrived with two different albums.
        processor.process(
                withAlbum("The Monster", "Eminem", "The Marshall Mathers LP2 (Deluxe)", null));
        processor.process(
                new PlayReport(
                        "The Monster",
                        "Eminem",
                        Optional.of("The Marshall Mathers LP2"),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        REPEAT_PLAY,
                        Optional.empty()));

        Track track = repositories.tracks.only();
        Album deluxe = repositories.albums.byIdentity.values().iterator().next();
        assertThat(track.albumId()).contains(deluxe.id());
    }

    @Test
    void createsNoAlbumForAPlayWithoutOne() {
        processor.process(play("Tempo", "Lizzo", FIRST_PLAY));

        assertThat(repositories.albums.byIdentity).isEmpty();
        assertThat(repositories.tracks.only().albumId()).isEmpty();
    }

    // --- filling in optional values ---

    @Test
    void fillsInDurationAndArtworkFromALaterPlay() {
        processor.process(play("The Fool", "Qveen Herby", FIRST_PLAY));
        processor.process(
                new PlayReport(
                        "The Fool",
                        "Qveen Herby",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(Duration.ofSeconds(200)),
                        Optional.of(ARTWORK),
                        REPEAT_PLAY,
                        Optional.empty()));

        Track track = repositories.tracks.only();
        assertThat(track.duration()).contains(Duration.ofSeconds(200));
        assertThat(track.artworkUrl()).contains(ARTWORK);
    }

    @Test
    void writesTheTrackOnlyWhenSomethingChanged() {
        processor.process(play("Tempo", "Lizzo", FIRST_PLAY)); // nothing optional to store
        assertThat(repositories.tracks.updates).isZero();

        processor.process(fullPlay(REPEAT_PLAY)); // album, duration, artwork arrive
        assertThat(repositories.tracks.updates).isEqualTo(1);

        processor.process(fullPlay(REPEAT_PLAY.plusSeconds(300))); // already known: no write
        assertThat(repositories.tracks.updates).isEqualTo(1);
    }

    // --- listeners (Observer) ---

    @Test
    void tellsListenersAboutNewPlays() {
        java.util.List<String> heard = new java.util.ArrayList<>();
        processor.addListener(play -> heard.add(play.trackTitle()));

        processor.process(play("Tempo", "Lizzo", FIRST_PLAY));

        assertThat(heard).containsExactly("Tempo");
    }

    @Test
    void doesNotTellListenersAboutDuplicates() {
        processor.process(play("Tempo", "Lizzo", FIRST_PLAY));
        java.util.List<String> heard = new java.util.ArrayList<>();
        processor.addListener(play -> heard.add(play.trackTitle()));

        processor.process(play("Tempo", "Lizzo", FIRST_PLAY));

        assertThat(heard).isEmpty();
    }

    @Test
    void aFailingListenerChangesNothing() {
        java.util.List<String> heard = new java.util.ArrayList<>();
        processor.addListener(
                play -> {
                    throw new IllegalStateException("broken listener");
                });
        processor.addListener(play -> heard.add(play.trackTitle()));

        PlayOutcome outcome = processor.process(play("Tempo", "Lizzo", FIRST_PLAY));

        assertThat(outcome).isEqualTo(PlayOutcome.SAVED); // the play is saved anyway
        assertThat(heard).containsExactly("Tempo"); // and later listeners still run
    }

    @Test
    void removedListenersHearNothing() {
        java.util.List<String> heard = new java.util.ArrayList<>();
        PlayListener listener = play -> heard.add(play.trackTitle());
        processor.addListener(listener);
        processor.removeListener(listener);

        processor.process(play("Tempo", "Lizzo", FIRST_PLAY));

        assertThat(heard).isEmpty();
    }

    // --- failures ---

    @Test
    void passesStorageFailuresOnSoTheReceiverCanReply500() {
        repositories.events.failNextSave = true;

        assertThatThrownBy(() -> processor.process(play("Tempo", "Lizzo", FIRST_PLAY)))
                .isInstanceOf(RepositoryException.class);
    }

    @Test
    void recoversAfterAFailureBecauseEveryStepIsIdempotent() {
        repositories.events.failNextSave = true;
        assertThatThrownBy(() -> processor.process(play("Tempo", "Lizzo", FIRST_PLAY)))
                .isInstanceOf(RepositoryException.class);

        // The artist and track from the failed attempt are reused; nothing is duplicated.
        assertThat(processor.process(play("Tempo", "Lizzo", FIRST_PLAY)))
                .isEqualTo(PlayOutcome.SAVED);
        assertThat(repositories.artists.byKey).hasSize(1);
        assertThat(repositories.tracks.byIdentity).hasSize(1);
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> processor.process(null)).isInstanceOf(NullPointerException.class);
    }

    // --- helpers ---

    private static PlayReport play(String title, String artist, Instant playedAt) {
        return new PlayReport(
                title,
                artist,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                playedAt,
                Optional.of("youtube-music"));
    }

    private static PlayReport withAlbum(
            String title, String artist, String album, String albumArtist) {
        return new PlayReport(
                title,
                artist,
                Optional.of(album),
                Optional.ofNullable(albumArtist),
                Optional.empty(),
                Optional.empty(),
                FIRST_PLAY,
                Optional.empty());
    }

    private static PlayReport fullPlay(Instant playedAt) {
        return new PlayReport(
                "Tempo",
                "Lizzo",
                Optional.of("Cuz I Love You (Super Deluxe)"),
                Optional.empty(),
                Optional.of(Duration.ofSeconds(175)),
                Optional.of(ARTWORK),
                playedAt,
                Optional.empty());
    }
}
