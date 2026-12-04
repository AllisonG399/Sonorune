package com.sonorune.core.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.application.usecase.BuildMusicCard;
import com.sonorune.core.domain.model.CardDestination;
import com.sonorune.core.domain.model.CardSetup;
import com.sonorune.core.domain.model.CardStatus;
import com.sonorune.core.domain.model.CardStatus.State;
import com.sonorune.core.domain.model.CardToken;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.domain.model.TrackId;
import com.sonorune.core.ports.CardPublishException;
import com.sonorune.core.ports.CardPublishException.Reason;
import com.sonorune.core.ports.CardPublisher;
import com.sonorune.core.ports.CardTokenStore;
import com.sonorune.core.ports.CardTokenStoreException;
import com.sonorune.core.ports.ListeningEventRepository;
import com.sonorune.core.ports.RepositoryException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import org.junit.jupiter.api.Test;

class CardPublishingServiceTest {

    private static final Instant START = Instant.parse("2026-12-04T15:00:00Z");
    private static final CardDestination DESTINATION =
            CardDestination.of("AllisonG399", "AllisonG399");
    private static final CardSetup ON = new CardSetup(true, Optional.of(DESTINATION));
    // Made up; not a real credential.
    private static final CardToken TOKEN =
            CardToken.of("github_pat_FAKE_token_for_tests_0123456789abcdefgh");

    private final MutableClock clock = new MutableClock(START);
    private final FakeHistory history = new FakeHistory();
    private final PlaybackTracker playback = new PlaybackTracker(clock);
    private final FakePublisher publisher = new FakePublisher();
    private final FakeTokens tokens = new FakeTokens();
    private final List<CardStatus> statuses = new ArrayList<>();
    private final CardPublishingService service =
            new CardPublishingService(
                    new BuildMusicCard(history, playback),
                    card ->
                            "svg of "
                                    + card.top()
                                            .map(top -> top.song().title() + " " + top.state())
                                            .orElse("nothing"),
                    publisher,
                    tokens,
                    clock);

    {
        service.addStatusListener(statuses::add);
        history.plays.add(play("Ritual", START.minus(Duration.ofHours(1))));
    }

    // --- off until set up ---

    @Test
    void isOffByDefaultAndPublishesNothing() {
        tokens.token = Optional.of(TOKEN);

        service.tick();

        assertThat(publisher.calls).isEmpty();
        assertThat(service.status().state()).isEqualTo(State.OFF);
    }

    @Test
    void asksForTheRepositoryFirst() {
        tokens.token = Optional.of(TOKEN);
        service.configure(new CardSetup(true, Optional.empty()));

        service.tick();

        assertThat(publisher.calls).isEmpty();
        assertThat(service.status().state()).isEqualTo(State.NEEDS_SETUP);
        assertThat(service.status().message()).contains("repository");
    }

    @Test
    void asksForTheToken() {
        service.configure(ON);

        service.tick();

        assertThat(publisher.calls).isEmpty();
        assertThat(service.status().state()).isEqualTo(State.NEEDS_SETUP);
        assertThat(service.status().message()).contains("token");
    }

    @Test
    void explainsATokenStoreThatCantBeRead() {
        service.configure(ON);
        tokens.failure =
                new CardTokenStoreException(
                        "Couldn't read the GitHub token from the system's secure storage");

        service.tick();

        assertThat(service.status().state()).isEqualTo(State.NEEDS_SETUP);
        assertThat(service.status().message()).contains("secure storage");
    }

    // --- publishing when the card changes, at most every 10 minutes ---

    @Test
    void publishesOnceSetUp() {
        setUp();

        service.tick();

        assertThat(publisher.calls).containsExactly("svg of Ritual LAST_PLAYED");
        assertThat(publisher.destinations).containsExactly(DESTINATION);
        assertThat(service.status().state()).isEqualTo(State.PUBLISHED);
        assertThat(service.status().publishedAt()).contains(START);
    }

    @Test
    void neverPublishesAnUnchangedCard() {
        setUp();
        service.tick();

        clock.advance(Duration.ofMinutes(30));
        service.tick();

        assertThat(publisher.calls).hasSize(1);
    }

    @Test
    void waitsTenMinutesBeforePublishingAChange() {
        setUp();
        service.tick();

        playback.nowPlaying(longReport("Hero"), clock.instant()); // a song starts 2 minutes later
        clock.advance(Duration.ofMinutes(2));
        service.tick();
        assertThat(publisher.calls).hasSize(1); // too soon

        clock.advance(Duration.ofMinutes(8));
        service.tick();
        assertThat(publisher.calls)
                .containsExactly("svg of Ritual LAST_PLAYED", "svg of Hero LISTENING_NOW");
    }

    @Test
    void publishesTheNewestCardAfterSeveralChanges() {
        setUp();
        service.tick();

        playback.nowPlaying(longReport("Hero"), clock.instant());
        clock.advance(Duration.ofMinutes(3));
        service.tick();
        playback.nowPlaying(longReport("Universe"), clock.instant());
        clock.advance(Duration.ofMinutes(7));
        service.tick();

        assertThat(publisher.calls).last().isEqualTo("svg of Universe LISTENING_NOW");
        assertThat(publisher.calls).hasSize(2); // the in-between song was never pushed
    }

    @Test
    void publishesOnceMoreWhenTheLiveSongEnds() {
        setUp();
        playback.nowPlaying(report("Hero"), clock.instant()); // 200 s long
        service.tick();

        clock.advance(Duration.ofMinutes(10)); // the tab was closed: the song expired
        service.tick();

        assertThat(publisher.calls)
                .containsExactly("svg of Hero LISTENING_NOW", "svg of Ritual LAST_PLAYED");
    }

    @Test
    void countsAnUpToDateCardOnGitHubAsPublished() {
        setUp();
        publisher.outcomes.add(CardPublisher.Outcome.UNCHANGED);

        service.tick();

        assertThat(service.status().state()).isEqualTo(State.PUBLISHED);
    }

    // --- failures ---

    @Test
    void retriesATemporaryFailureAtTheNextAllowedTime() {
        setUp();
        publisher.failures.add(failure(Reason.UNAVAILABLE, Optional.empty()));

        service.tick();
        assertThat(service.status().state()).isEqualTo(State.RETRYING);
        assertThat(service.status().nextAttempt()).contains(START.plus(Duration.ofMinutes(10)));

        clock.advance(Duration.ofMinutes(5));
        service.tick();
        assertThat(publisher.calls).hasSize(1); // waits

        clock.advance(Duration.ofMinutes(5));
        service.tick();
        assertThat(publisher.calls).hasSize(2);
        assertThat(service.status().state()).isEqualTo(State.PUBLISHED);
    }

    @Test
    void waitsAsLongAsGitHubAsksWhenRateLimited() {
        setUp();
        Instant reset = START.plus(Duration.ofMinutes(45));
        publisher.failures.add(failure(Reason.RATE_LIMITED, Optional.of(reset)));
        service.tick();

        clock.advance(Duration.ofMinutes(20));
        service.tick();
        service.publishNow(); // even "Publish now" respects GitHub's limit
        assertThat(publisher.calls).hasSize(1);

        clock.advance(Duration.ofMinutes(25));
        service.tick();
        assertThat(publisher.calls).hasSize(2);
    }

    @Test
    void stopsAfterAFailureOnlyTheUserCanFix() {
        setUp();
        publisher.failures.add(failure(Reason.BAD_TOKEN, Optional.empty()));
        service.tick();

        playback.nowPlaying(report("Hero"), clock.instant());
        clock.advance(Duration.ofHours(2));
        service.tick();

        assertThat(publisher.calls).hasSize(1); // no hammering GitHub with a bad token
        assertThat(service.status().state()).isEqualTo(State.STOPPED);
        assertThat(service.status().message()).contains("rejected");
    }

    @Test
    void triesAgainOnceTheTokenChanges() {
        setUp();
        publisher.failures.add(failure(Reason.BAD_TOKEN, Optional.empty()));
        service.tick();
        clock.advance(Duration.ofMinutes(10));

        service.tokenChanged();
        service.tick();

        assertThat(publisher.calls).hasSize(2);
        assertThat(service.status().state()).isEqualTo(State.PUBLISHED);
    }

    @Test
    void triesAgainOnceTheSettingsChange() {
        setUp();
        publisher.failures.add(failure(Reason.NOT_FOUND, Optional.empty()));
        service.tick();
        clock.advance(Duration.ofMinutes(10));

        service.configure(
                new CardSetup(true, Optional.of(CardDestination.of("AllisonG399", "other-repo"))));
        service.tick();

        assertThat(publisher.destinations)
                .last()
                .isEqualTo(CardDestination.of("AllisonG399", "other-repo"));
    }

    @Test
    void keepsTryingWhenTheHistoryCantBeRead() {
        setUp();
        history.failure = new RepositoryException("closed: damaged");

        service.tick();

        assertThat(publisher.calls).isEmpty();
        assertThat(service.status().state()).isEqualTo(State.RETRYING);
    }

    @Test
    void neverLetsAnUnexpectedErrorEscape() {
        setUp();
        publisher.unexpected = new IllegalStateException("bug");

        service.tick(); // doesn't throw

        assertThat(service.status().state()).isEqualTo(State.RETRYING);
    }

    // --- "Publish now", turning off, and the status ---

    @Test
    void publishNowSkipsTheTenMinuteWait() {
        setUp();
        service.tick();
        playback.nowPlaying(report("Hero"), clock.instant());
        clock.advance(Duration.ofMinutes(1));

        service.publishNow();

        assertThat(publisher.calls).hasSize(2);
    }

    @Test
    void publishNowTriesAgainAfterAStop() {
        setUp();
        publisher.failures.add(failure(Reason.NO_ACCESS, Optional.empty()));
        service.tick();

        service.publishNow();

        assertThat(publisher.calls).hasSize(2);
    }

    @Test
    void publishesNothingOnceTurnedOff() {
        setUp();
        service.tick();
        service.configure(new CardSetup(false, Optional.of(DESTINATION)));

        playback.nowPlaying(report("Hero"), clock.instant());
        clock.advance(Duration.ofHours(1));
        service.tick();

        assertThat(publisher.calls).hasSize(1);
        assertThat(service.status().state()).isEqualTo(State.OFF);
    }

    @Test
    void tellsListenersOnlyAboutChanges() {
        setUp();
        service.tick();
        service.tick();

        assertThat(statuses)
                .extracting(CardStatus::state)
                .containsExactly(State.WAITING, State.PUBLISHED);
    }

    @Test
    void rejectsMissingArguments() {
        assertThatThrownBy(() -> service.configure(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> service.addStatusListener(null))
                .isInstanceOf(NullPointerException.class);
    }

    // --- helpers ---

    private void setUp() {
        tokens.token = Optional.of(TOKEN);
        service.configure(ON);
    }

    private static CardPublishException failure(Reason reason, Optional<Instant> retryAfter) {
        String message =
                reason == Reason.BAD_TOKEN ? "GitHub rejected the token." : "Failed: " + reason;
        return new CardPublishException(reason, message, retryAfter);
    }

    private static RecentPlay play(String title, Instant playedAt) {
        return new RecentPlay(playedAt, title, "David Kushner", Optional.empty(), Optional.empty());
    }

    private PlayReport report(String title) {
        return report(title, Duration.ofSeconds(200));
    }

    /** A song that is still playing ten minutes later, like a long mix or a slow listen. */
    private PlayReport longReport(String title) {
        return report(title, Duration.ofMinutes(30));
    }

    private PlayReport report(String title, Duration length) {
        return new PlayReport(
                title,
                "David Kushner",
                Optional.empty(),
                Optional.empty(),
                Optional.of(length),
                Optional.empty(),
                clock.instant(),
                Optional.of("youtube-music"));
    }

    private static final class FakePublisher implements CardPublisher {
        final List<String> calls = new ArrayList<>();
        final List<CardDestination> destinations = new ArrayList<>();
        final Queue<CardPublishException> failures = new ArrayDeque<>();
        final Queue<Outcome> outcomes = new ArrayDeque<>();
        RuntimeException unexpected;

        @Override
        public Outcome publish(CardDestination destination, String svg, CardToken token) {
            calls.add(svg);
            destinations.add(destination);
            if (unexpected != null) {
                throw unexpected;
            }
            CardPublishException failure = failures.poll();
            if (failure != null) {
                throw failure;
            }
            Outcome outcome = outcomes.poll();
            return outcome != null ? outcome : Outcome.PUBLISHED;
        }
    }

    private static final class FakeTokens implements CardTokenStore {
        Optional<CardToken> token = Optional.empty();
        CardTokenStoreException failure;

        @Override
        public void save(CardToken newToken) {
            token = Optional.of(newToken);
        }

        @Override
        public Optional<CardToken> load() {
            if (failure != null) {
                throw failure;
            }
            return token;
        }

        @Override
        public void remove() {
            token = Optional.empty();
        }
    }

    private static final class FakeHistory implements ListeningEventRepository {
        final List<RecentPlay> plays = new ArrayList<>();
        RepositoryException failure;

        @Override
        public boolean saveIfAbsent(TrackId trackId, Instant playedAt, Optional<String> source) {
            throw new UnsupportedOperationException("the card only reads");
        }

        @Override
        public List<RecentPlay> findMostRecent(int limit) {
            if (failure != null) {
                throw failure;
            }
            return plays.subList(0, Math.min(limit, plays.size()));
        }
    }
}
