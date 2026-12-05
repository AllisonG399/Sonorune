package com.sonorune.core.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.application.service.PlaybackTracker;
import com.sonorune.core.domain.model.MusicCard;
import com.sonorune.core.domain.model.MusicCard.Song;
import com.sonorune.core.domain.model.MusicCard.State;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.domain.model.TrackId;
import com.sonorune.core.ports.ListeningEventRepository;
import com.sonorune.core.ports.RepositoryException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BuildMusicCardTest {

    private static final Instant NOW = Instant.parse("2026-12-04T15:00:00Z");

    private final FakeHistory history = new FakeHistory();
    private final MovableClock clock = new MovableClock(NOW);
    private final PlaybackTracker playback = new PlaybackTracker(clock);
    private final BuildMusicCard buildCard = new BuildMusicCard(history, playback);

    // --- nothing yet ---

    @Test
    void isEmptyWhenNothingWasPlayed() {
        assertThat(buildCard.execute()).isEqualTo(MusicCard.EMPTY);
    }

    // --- nothing live: the latest play is on top ---

    @Test
    void putsTheLatestPlayOnTopAndTheNextFiveBelow() {
        history.plays = plays(7); // "Song 1" is the newest

        MusicCard card = buildCard.execute();

        assertThat(card.top().orElseThrow().state()).isEqualTo(State.LAST_PLAYED);
        assertThat(card.top().orElseThrow().song().title()).isEqualTo("Song 1");
        assertThat(card.recent())
                .extracting(Song::title)
                .containsExactly("Song 2", "Song 3", "Song 4", "Song 5", "Song 6");
    }

    @Test
    void showsFewerRowsWhenTheHistoryIsShort() {
        history.plays = plays(3);

        MusicCard card = buildCard.execute();

        assertThat(card.top().orElseThrow().song().title()).isEqualTo("Song 1");
        assertThat(card.recent()).extracting(Song::title).containsExactly("Song 2", "Song 3");
    }

    @Test
    void asksTheHistoryForOneMoreThanTheList() {
        buildCard.execute();

        assertThat(history.requestedLimit).isEqualTo(MusicCard.RECENT_COUNT + 1);
    }

    // --- a song is live ---

    @Test
    void putsTheLiveSongOnTopAndTheFiveNewestPlaysBelow() {
        history.plays = plays(7);
        playback.nowPlaying(report("Run Away to Mars", "Talk", NOW), NOW);

        MusicCard card = buildCard.execute();

        assertThat(card.top().orElseThrow().state()).isEqualTo(State.LISTENING_NOW);
        assertThat(card.top().orElseThrow().song().title()).isEqualTo("Run Away to Mars");
        assertThat(card.top().orElseThrow().song().album()).contains("Run Away to Mars (album)");
        assertThat(card.recent())
                .extracting(Song::title)
                .containsExactly("Song 1", "Song 2", "Song 3", "Song 4", "Song 5");
    }

    @Test
    void showsAPausedSongAsPaused() {
        playback.nowPlaying(report("Hero", "David Kushner", NOW), NOW);
        playback.paused(report("Hero", "David Kushner", NOW), NOW.plusSeconds(10));

        assertThat(buildCard.execute().top().orElseThrow().state()).isEqualTo(State.PAUSED);
    }

    @Test
    void doesNotListTheLiveSongTwiceOnceItIsSaved() {
        // Web Scrobbler saves the play halfway through, while it is still playing.
        Instant started = NOW.minusSeconds(100);
        history.plays = new ArrayList<>(plays(6));
        history.plays.add(0, played("hero", "DAVID KUSHNER", started)); // matched by name key
        playback.nowPlaying(report("Hero", "David Kushner", started), NOW);

        MusicCard card = buildCard.execute();

        assertThat(card.top().orElseThrow().song().title()).isEqualTo("Hero");
        assertThat(card.recent())
                .extracting(Song::title)
                .containsExactly("Song 1", "Song 2", "Song 3", "Song 4", "Song 5");
    }

    @Test
    void keepsAnEarlierPlayOfTheLiveSong() {
        // A repeat play is a different play (ADR 0006): it stays in the list.
        history.plays = List.of(played("Hero", "David Kushner", NOW.minus(Duration.ofHours(2))));
        playback.nowPlaying(report("Hero", "David Kushner", NOW), NOW);

        assertThat(buildCard.execute().recent()).extracting(Song::title).containsExactly("Hero");
    }

    @Test
    void fallsBackToTheLatestPlayOnceTheLiveSongExpires() {
        history.plays = plays(2);
        playback.nowPlaying(report("Run Away to Mars", "Talk", NOW), NOW); // 204 s long

        clock.now = NOW.plus(Duration.ofMinutes(4)); // the tab was closed: no more events
        MusicCard card = buildCard.execute();

        assertThat(card.top().orElseThrow().state()).isEqualTo(State.LAST_PLAYED);
        assertThat(card.top().orElseThrow().song().title()).isEqualTo("Song 1");
    }

    @Test
    void showsTheLiveSongEvenWithAnEmptyHistory() {
        playback.nowPlaying(report("Hero", "David Kushner", NOW), NOW);

        MusicCard card = buildCard.execute();

        assertThat(card.top().orElseThrow().song().title()).isEqualTo("Hero");
        assertThat(card.recent()).isEmpty();
    }

    // --- failures ---

    @Test
    void passesOnAFailureToReadTheHistory() {
        history.failure = new RepositoryException("closed: damaged");

        assertThatThrownBy(buildCard::execute).isInstanceOf(RepositoryException.class);
    }

    @Test
    void neverListsMoreThanFive() {
        assertThatThrownBy(
                        () ->
                                new MusicCard(
                                        Optional.empty(), plays(6).stream().map(Song::of).toList()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsMissingArguments() {
        assertThatThrownBy(() -> new BuildMusicCard(null, playback))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new BuildMusicCard(history, null))
                .isInstanceOf(NullPointerException.class);
    }

    // --- helpers ---

    /** "Song 1" (newest) … "Song n", one minute apart. */
    private static List<RecentPlay> plays(int count) {
        List<RecentPlay> plays = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            plays.add(played("Song " + i, "Artist " + i, NOW.minus(Duration.ofMinutes(10L * i))));
        }
        return plays;
    }

    private static RecentPlay played(String title, String artist, Instant playedAt) {
        return new RecentPlay(
                playedAt,
                title,
                artist,
                Optional.of(title + " (album)"),
                Optional.of(URI.create("https://lh3.googleusercontent.com/" + title.length())));
    }

    private static PlayReport report(String title, String artist, Instant playedAt) {
        return new PlayReport(
                title,
                artist,
                Optional.of(title + " (album)"),
                Optional.empty(),
                Optional.of(Duration.ofSeconds(204)),
                Optional.empty(),
                playedAt,
                Optional.of("youtube-music"));
    }

    private static final class FakeHistory implements ListeningEventRepository {
        List<RecentPlay> plays = List.of();
        RepositoryException failure;
        int requestedLimit;

        @Override
        public boolean saveIfAbsent(TrackId trackId, Instant playedAt, Optional<String> source) {
            throw new UnsupportedOperationException("the card only reads");
        }

        @Override
        public List<RecentPlay> findMostRecent(int limit) {
            requestedLimit = limit;
            if (failure != null) {
                throw failure;
            }
            return plays.subList(0, Math.min(limit, plays.size()));
        }
    }

    private static final class MovableClock extends Clock {
        Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
