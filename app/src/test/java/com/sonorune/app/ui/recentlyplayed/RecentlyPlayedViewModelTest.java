package com.sonorune.app.ui.recentlyplayed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.app.ui.common.QueuedExecutor;
import com.sonorune.app.ui.recentlyplayed.RecentlyPlayedViewModel.State;
import com.sonorune.core.application.usecase.GetRecentPlays;
import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.domain.model.TrackId;
import com.sonorune.core.ports.ListeningEventRepository;
import com.sonorune.core.ports.RepositoryException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * Plain Java with JavaFX properties and queued executors standing in for the threads, so the view
 * model is tested without starting JavaFX (MVVM).
 */
class RecentlyPlayedViewModelTest {

    private static final Instant NOW = Instant.parse("2026-12-04T15:00:00Z");
    private static final URI MARS_COVER = URI.create("https://lh3.googleusercontent.com/mars");
    private static final Path MARS_FILE = Path.of("artwork", "mars.jpg");

    private final FakeHistory history = new FakeHistory();
    private final Map<URI, Optional<Path>> covers = new HashMap<>();
    private final List<URI> coverRequests = new ArrayList<>();
    private final QueuedExecutor listWorker = new QueuedExecutor();
    private final QueuedExecutor coverWorker = new QueuedExecutor();
    private final QueuedExecutor uiThread = new QueuedExecutor();
    private final SettableClock clock = new SettableClock(NOW);

    private final Function<URI, Optional<Path>> coverLookup =
            url -> {
                coverRequests.add(url);
                if (!covers.containsKey(url)) {
                    throw new IllegalStateException("download failed");
                }
                return covers.get(url);
            };

    private final RecentlyPlayedViewModel viewModel =
            new RecentlyPlayedViewModel(
                    new GetRecentPlays(history),
                    coverLookup,
                    new BackgroundRunner(listWorker, uiThread),
                    new BackgroundRunner(coverWorker, uiThread),
                    new RelativeTimeFormatter(clock));

    @Test
    void startsLoading() {
        assertThat(viewModel.stateProperty().get()).isEqualTo(State.LOADING);
        assertThat(viewModel.messageProperty().get()).isEqualTo("Loading…");
        assertThat(viewModel.rows()).isEmpty();
    }

    @Test
    void readsTheHistoryInTheBackground() {
        history.plays = List.of(mars(NOW));

        viewModel.reload();

        assertThat(history.reads).isZero(); // not on the calling (JavaFX) thread
        listWorker.runAll();
        assertThat(history.reads).isEqualTo(1);
        assertThat(viewModel.rows()).isEmpty(); // the result waits for the JavaFX thread
    }

    @Test
    void showsThePlaysNewestFirst() {
        history.plays =
                List.of(
                        mars(NOW.minus(Duration.ofMinutes(3))),
                        keane(NOW.minus(Duration.ofHours(2))));

        load();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.CONTENT);
        assertThat(viewModel.messageProperty().get()).isEmpty();
        assertThat(viewModel.rows())
                .extracting(
                        RecentPlayRow::title,
                        RecentPlayRow::subtitle,
                        row -> row.timeProperty().get())
                .containsExactly(
                        tuple("Run Away to Mars", "Talk · Run Away to Mars", "3 min ago"),
                        tuple("Somewhere Only We Know", "Keane", "2 h ago"));
    }

    @Test
    void showsTheEmptyMessageWhenNothingWasPlayed() {
        load();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.EMPTY);
        assertThat(viewModel.messageProperty().get())
                .isEqualTo(RecentlyPlayedViewModel.EMPTY_MESSAGE)
                .startsWith("Nothing played yet.");
        assertThat(viewModel.rows()).isEmpty();
    }

    @Test
    void explainsAFailureToReadTheHistory() {
        history.failure = new RepositoryException("database is locked");

        load();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.ERROR);
        assertThat(viewModel.messageProperty().get())
                .isEqualTo(RecentlyPlayedViewModel.ERROR_MESSAGE)
                .doesNotContain("database is locked"); // no technical details in the window
        assertThat(viewModel.rows()).isEmpty();
    }

    @Test
    void clearsTheOldListWhenAReloadFails() {
        history.plays = List.of(mars(NOW));
        load();

        history.failure = new RepositoryException("database is locked");
        load();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.ERROR);
        assertThat(viewModel.rows()).isEmpty();
    }

    @Test
    void recoversWhenAReloadSucceedsAfterAFailure() {
        history.failure = new RepositoryException("database is locked");
        load();

        history.failure = null;
        history.plays = List.of(mars(NOW));
        load();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.CONTENT);
        assertThat(viewModel.rows()).hasSize(1);
    }

    @Test
    void keepsTheCurrentListOnScreenWhileReloading() {
        history.plays = List.of(mars(NOW));
        load();

        history.plays = List.of(keane(NOW), mars(NOW.minusSeconds(200)));
        viewModel.reload();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.CONTENT); // no "Loading…"
        assertThat(viewModel.rows())
                .extracting(RecentPlayRow::title)
                .containsExactly("Run Away to Mars");

        listWorker.runAll();
        uiThread.runAll();
        assertThat(viewModel.rows())
                .extracting(RecentPlayRow::title)
                .containsExactly("Somewhere Only We Know", "Run Away to Mars");
    }

    @Test
    void showsTheCoverOnceItHasLoaded() {
        covers.put(MARS_COVER, Optional.of(MARS_FILE));
        history.plays = List.of(mars(NOW));
        load();
        RecentPlayRow row = viewModel.rows().get(0);

        assertThat(row.coverProperty().get()).isNull(); // placeholder while loading

        coverWorker.runAll();
        uiThread.runAll();
        assertThat(row.coverProperty().get()).isEqualTo(MARS_FILE);
    }

    @Test
    void showsTheListBeforeAnyCoverHasLoaded() {
        covers.put(MARS_COVER, Optional.of(MARS_FILE));
        history.plays = List.of(mars(NOW));

        load(); // the cover worker hasn't run

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.CONTENT);
        assertThat(coverRequests).isEmpty();
    }

    @Test
    void keepsThePlaceholderWhenTheCoverIsUnavailable() {
        covers.put(MARS_COVER, Optional.empty());
        history.plays = List.of(mars(NOW));
        load();

        coverWorker.runAll();
        uiThread.runAll();

        assertThat(viewModel.rows().get(0).coverProperty().get()).isNull();
    }

    @Test
    void keepsThePlaceholderWhenLoadingTheCoverFails() {
        history.plays = List.of(mars(NOW)); // no entry in covers: the lookup throws
        load();

        coverWorker.runAll();
        uiThread.runAll();

        assertThat(coverRequests).containsExactly(MARS_COVER);
        assertThat(viewModel.rows().get(0).coverProperty().get()).isNull();
        assertThat(viewModel.stateProperty().get()).isEqualTo(State.CONTENT);
    }

    @Test
    void doesNotLookUpACoverForAPlayWithoutArtwork() {
        history.plays = List.of(keane(NOW));
        load();

        coverWorker.runAll();

        assertThat(coverRequests).isEmpty();
    }

    @Test
    void updatesTheTimesAsTimePasses() {
        history.plays = List.of(mars(NOW));
        load();
        assertThat(viewModel.rows().get(0).timeProperty().get()).isEqualTo("just now");

        clock.now = NOW.plus(Duration.ofMinutes(5));
        viewModel.refreshTimes();

        assertThat(viewModel.rows().get(0).timeProperty().get()).isEqualTo("5 min ago");
        assertThat(history.reads).isEqualTo(1); // without reading the history again
    }

    // --- a damaged or unavailable history (ADR 0016) ---

    @Test
    void showsADatabaseProblemInsteadOfTheList() {
        history.plays = List.of(mars(NOW));
        load();

        viewModel.showDatabaseProblem("The history is damaged.");

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.ERROR);
        assertThat(viewModel.messageProperty().get()).isEqualTo("The history is damaged.");
        assertThat(viewModel.rows()).isEmpty();
    }

    @Test
    void doesNotReadTheHistoryWhileItHasAProblem() {
        viewModel.showDatabaseProblem("The history is damaged.");

        viewModel.reload();
        listWorker.runAll();
        uiThread.runAll();

        assertThat(history.reads).isZero();
        assertThat(viewModel.messageProperty().get()).isEqualTo("The history is damaged.");
    }

    @Test
    void keepsTheSpecificMessageIfAReadFailsMeanwhile() {
        history.failure = new RepositoryException("closed");
        viewModel.reload(); // already on its way when the problem is reported
        viewModel.showDatabaseProblem("The history is damaged.");

        listWorker.runAll();
        uiThread.runAll();

        assertThat(viewModel.messageProperty().get()).isEqualTo("The history is damaged.");
    }

    @Test
    void loadsTheListOnceTheHistoryWorksAgain() {
        viewModel.showDatabaseProblem("The history is unavailable.");
        history.plays = List.of(mars(NOW));

        viewModel.clearDatabaseProblem();
        listWorker.runAll();
        uiThread.runAll();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.CONTENT);
        assertThat(viewModel.rows()).hasSize(1);
    }

    @Test
    void clearingWithoutAProblemChangesNothing() {
        viewModel.clearDatabaseProblem();

        assertThat(history.reads).isZero();
        assertThat(viewModel.stateProperty().get()).isEqualTo(State.LOADING);
    }

    @Test
    void doesNotLetTheViewChangeTheList() {
        history.plays = List.of(mars(NOW));
        load();

        assertThatThrownBy(() -> viewModel.rows().remove(0))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(viewModel.rows()).hasSize(1);
    }

    @Test
    void rejectsMissingArguments() {
        BackgroundRunner runner = new BackgroundRunner(Runnable::run, Runnable::run);
        RelativeTimeFormatter times = new RelativeTimeFormatter(clock);
        GetRecentPlays getRecentPlays = new GetRecentPlays(history);

        assertThatThrownBy(
                        () -> new RecentlyPlayedViewModel(null, coverLookup, runner, runner, times))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(
                        () ->
                                new RecentlyPlayedViewModel(
                                        getRecentPlays, null, runner, runner, times))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(
                        () ->
                                new RecentlyPlayedViewModel(
                                        getRecentPlays, coverLookup, null, runner, times))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(
                        () ->
                                new RecentlyPlayedViewModel(
                                        getRecentPlays, coverLookup, runner, null, times))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(
                        () ->
                                new RecentlyPlayedViewModel(
                                        getRecentPlays, coverLookup, runner, runner, null))
                .isInstanceOf(NullPointerException.class);
    }

    /** Reloads and lets the list worker and the JavaFX thread finish, but not the cover worker. */
    private void load() {
        viewModel.reload();
        listWorker.runAll();
        uiThread.runAll();
    }

    private static RecentPlay mars(Instant playedAt) {
        return new RecentPlay(
                playedAt,
                "Run Away to Mars",
                "Talk",
                Optional.of("Run Away to Mars"),
                Optional.of(MARS_COVER));
    }

    private static RecentPlay keane(Instant playedAt) {
        return new RecentPlay(
                playedAt, "Somewhere Only We Know", "Keane", Optional.empty(), Optional.empty());
    }

    /** Returns canned plays, or fails if told to, and counts the reads. */
    private static final class FakeHistory implements ListeningEventRepository {
        List<RecentPlay> plays = List.of();
        RepositoryException failure;
        int reads;

        @Override
        public boolean saveIfAbsent(TrackId trackId, Instant playedAt, Optional<String> source) {
            throw new UnsupportedOperationException("not used when reading");
        }

        @Override
        public List<RecentPlay> findMostRecent(int limit) {
            reads++;
            if (failure != null) {
                throw failure;
            }
            return plays;
        }
    }
}
