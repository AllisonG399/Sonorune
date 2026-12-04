package com.sonorune.core.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.domain.model.TrackId;
import com.sonorune.core.ports.ListeningEventRepository;
import com.sonorune.core.ports.RepositoryException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GetRecentPlaysTest {

    private static final Instant START = Instant.ofEpochSecond(1_796_317_758L);

    private final FakeEvents events = new FakeEvents();
    private final GetRecentPlays getRecentPlays = new GetRecentPlays(events);

    @Test
    void asksForTheFiveMostRecentPlays() {
        getRecentPlays.execute();

        assertThat(events.requestedLimit).isEqualTo(5);
    }

    @Test
    void returnsThePlaysInTheRepositorysOrder() {
        RecentPlay newer =
                new RecentPlay(
                        START.plusSeconds(200),
                        "Run Away to Mars",
                        "Talk",
                        Optional.of("Run Away to Mars"),
                        Optional.of(URI.create("https://lh3.googleusercontent.com/cover")));
        RecentPlay older =
                new RecentPlay(
                        START,
                        "Somewhere Only We Know",
                        "Keane",
                        Optional.empty(),
                        Optional.empty());
        events.plays = List.of(newer, older);

        assertThat(getRecentPlays.execute()).containsExactly(newer, older);
    }

    @Test
    void returnsNothingWhenNothingWasPlayed() {
        assertThat(getRecentPlays.execute()).isEmpty();
    }

    @Test
    void passesOnAFailureToReadTheHistory() {
        RepositoryException failure = new RepositoryException("database is locked");
        events.failure = failure;

        assertThatThrownBy(getRecentPlays::execute).isSameAs(failure);
    }

    @Test
    void rejectsAMissingRepository() {
        assertThatThrownBy(() -> new GetRecentPlays(null)).isInstanceOf(NullPointerException.class);
    }

    /** Remembers what it was asked for and returns canned plays, or fails if told to. */
    private static final class FakeEvents implements ListeningEventRepository {
        List<RecentPlay> plays = List.of();
        RepositoryException failure;
        int requestedLimit;

        @Override
        public boolean saveIfAbsent(TrackId trackId, Instant playedAt, Optional<String> source) {
            throw new UnsupportedOperationException("not used when reading");
        }

        @Override
        public List<RecentPlay> findMostRecent(int limit) {
            requestedLimit = limit;
            if (failure != null) {
                throw failure;
            }
            return plays;
        }
    }
}
