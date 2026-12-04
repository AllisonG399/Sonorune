package com.sonorune.app.ui.recentlyplayed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.app.ui.common.QueuedExecutor;
import com.sonorune.app.ui.recentlyplayed.NowPlayingViewModel.State;
import com.sonorune.core.application.service.PlaybackTracker;
import com.sonorune.core.application.usecase.GetNowPlaying;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.domain.model.RecentPlay;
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
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.junit.jupiter.api.Test;

/** Uses a real {@link PlaybackTracker} and queued executors; no JavaFX toolkit is started. */
class NowPlayingViewModelTest {

    private static final Instant NOW = Instant.parse("2026-12-04T15:00:00Z");
    private static final URI MARS_COVER = URI.create("https://lh3.googleusercontent.com/mars");
    private static final URI BAD_AT_LOVE_COVER =
            URI.create("https://lh3.googleusercontent.com/bal");
    private static final Path MARS_FILE = Path.of("artwork", "mars.jpg");
    private static final Path BAD_AT_LOVE_FILE = Path.of("artwork", "bal.jpg");

    private final SettableClock clock = new SettableClock(NOW);
    private final PlaybackTracker tracker = new PlaybackTracker(clock);
    private final ObservableList<RecentPlayRow> recentPlays = FXCollections.observableArrayList();
    private final Map<URI, Path> covers =
            new HashMap<>(Map.of(MARS_COVER, MARS_FILE, BAD_AT_LOVE_COVER, BAD_AT_LOVE_FILE));
    private final List<URI> coverRequests = new ArrayList<>();
    private final QueuedExecutor coverWorker = new QueuedExecutor();
    private final QueuedExecutor uiThread = new QueuedExecutor();

    private final Function<URI, Optional<Path>> coverLookup =
            url -> {
                coverRequests.add(url);
                return Optional.ofNullable(covers.get(url));
            };

    private final NowPlayingViewModel viewModel =
            new NowPlayingViewModel(
                    new GetNowPlaying(tracker),
                    recentPlays,
                    coverLookup,
                    new BackgroundRunner(coverWorker, uiThread));

    // --- nothing ---

    @Test
    void showsNothingWhenNothingIsPlayingAndNothingWasPlayed() {
        viewModel.refresh();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.NOTHING);
        assertThat(viewModel.titleProperty().get()).isEmpty();
        assertThat(viewModel.labelProperty().get()).isEmpty();
        assertThat(viewModel.coverProperty().get()).isNull();
    }

    // --- the live song ---

    @Test
    void showsTheSongThatIsPlaying() {
        tracker.nowPlaying(mars(), NOW);

        viewModel.refresh();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.PLAYING);
        assertThat(viewModel.labelProperty().get()).isEqualTo("Listening now");
        assertThat(viewModel.titleProperty().get()).isEqualTo("Run Away to Mars");
        assertThat(viewModel.subtitleProperty().get()).isEqualTo("Talk · Run Away to Mars");
    }

    @Test
    void showsWhenTheSongIsPaused() {
        tracker.nowPlaying(mars(), NOW);
        tracker.paused(mars(), NOW.plusSeconds(1));

        viewModel.refresh();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.PAUSED);
        assertThat(viewModel.labelProperty().get()).isEqualTo("Paused");
        assertThat(viewModel.titleProperty().get()).isEqualTo("Run Away to Mars");
    }

    @Test
    void loadsTheLiveCoverInTheBackground() {
        tracker.nowPlaying(mars(), NOW);

        viewModel.refresh();
        assertThat(coverRequests).isEmpty(); // not on the JavaFX thread
        assertThat(viewModel.coverProperty().get()).isNull();

        coverWorker.runAll();
        uiThread.runAll();
        assertThat(viewModel.coverProperty().get()).isEqualTo(MARS_FILE);
    }

    @Test
    void loadsTheLiveCoverOnlyOncePerSong() {
        tracker.nowPlaying(mars(), NOW);
        viewModel.refresh();
        viewModel.refresh();
        tracker.paused(mars(), NOW.plusSeconds(1));
        viewModel.refresh();
        tracker.resumed(mars(), NOW.plusSeconds(2));
        viewModel.refresh();

        coverWorker.runAll();
        uiThread.runAll();

        assertThat(coverRequests).containsExactly(MARS_COVER);
        assertThat(viewModel.coverProperty().get()).isEqualTo(MARS_FILE);
    }

    @Test
    void ignoresALateCoverForASongThatIsNoLongerPlaying() {
        tracker.nowPlaying(mars(), NOW);
        viewModel.refresh(); // Mars's cover is requested...
        tracker.nowPlaying(badAtLove(Optional.empty()), NOW.plusSeconds(5));
        viewModel.refresh(); // ...but the song changes before it arrives

        coverWorker.runAll();
        uiThread.runAll();

        assertThat(viewModel.titleProperty().get()).isEqualTo("Bad at Love");
        assertThat(viewModel.coverProperty().get()).isNull();
    }

    @Test
    void showsTheNewSongsCoverAfterASongChange() {
        tracker.nowPlaying(mars(), NOW);
        viewModel.refresh();
        coverWorker.runAll();
        uiThread.runAll();

        tracker.nowPlaying(badAtLove(Optional.of(BAD_AT_LOVE_COVER)), NOW.plusSeconds(5));
        viewModel.refresh();
        assertThat(viewModel.coverProperty().get()).isNull(); // not the old song's cover

        coverWorker.runAll();
        uiThread.runAll();
        assertThat(viewModel.coverProperty().get()).isEqualTo(BAD_AT_LOVE_FILE);
    }

    @Test
    void keepsThePlaceholderWhenTheLiveSongHasNoCover() {
        tracker.nowPlaying(badAtLove(Optional.empty()), NOW);

        viewModel.refresh();
        coverWorker.runAll();
        uiThread.runAll();

        assertThat(coverRequests).isEmpty();
        assertThat(viewModel.coverProperty().get()).isNull();
    }

    // --- the latest play, when nothing is live ---

    @Test
    void showsTheLatestPlayWhenNothingIsLive() {
        recentPlays.setAll(row("Somewhere Only We Know", "3 min ago"), row("Older", "2 h ago"));

        viewModel.refresh();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.LAST_PLAYED);
        assertThat(viewModel.labelProperty().get()).isEqualTo("Last played · 3 min ago");
        assertThat(viewModel.titleProperty().get()).isEqualTo("Somewhere Only We Know");
        assertThat(viewModel.subtitleProperty().get()).isEqualTo("Keane · Hopes and Fears");
    }

    @Test
    void followsTheLatestPlaysTimeAndCover() {
        RecentPlayRow latest = row("Somewhere Only We Know", "just now");
        recentPlays.setAll(latest);
        viewModel.refresh();

        latest.showTime("1 min ago");
        latest.showCover(MARS_FILE);

        assertThat(viewModel.labelProperty().get()).isEqualTo("Last played · 1 min ago");
        assertThat(viewModel.coverProperty().get()).isEqualTo(MARS_FILE);
        assertThat(coverRequests).isEmpty(); // the row loaded it, not the panel
    }

    @Test
    void showsTheNewLatestPlayAfterTheListReloads() {
        recentPlays.setAll(row("Somewhere Only We Know", "2 min ago"));
        viewModel.refresh();

        recentPlays.setAll(row("Bad at Love", "just now"));
        viewModel.refresh();

        assertThat(viewModel.titleProperty().get()).isEqualTo("Bad at Love");
        assertThat(viewModel.labelProperty().get()).isEqualTo("Last played · just now");
    }

    @Test
    void fallsBackToTheLatestPlayWhenTheLiveSongExpires() {
        recentPlays.setAll(row("Somewhere Only We Know", "5 min ago"));
        tracker.nowPlaying(mars(), NOW); // 204 seconds long
        viewModel.refresh();
        assertThat(viewModel.stateProperty().get()).isEqualTo(State.PLAYING);

        clock.now = NOW.plus(Duration.ofMinutes(4)); // the tab was closed: no more events
        viewModel.refresh();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.LAST_PLAYED);
        assertThat(viewModel.titleProperty().get()).isEqualTo("Somewhere Only We Know");
    }

    @Test
    void switchesFromTheLatestPlayToANewLiveSong() {
        RecentPlayRow latest = row("Somewhere Only We Know", "5 min ago");
        latest.showCover(BAD_AT_LOVE_FILE);
        recentPlays.setAll(latest);
        viewModel.refresh();

        tracker.nowPlaying(mars(), NOW);
        viewModel.refresh();

        assertThat(viewModel.labelProperty().get()).isEqualTo("Listening now");
        assertThat(viewModel.coverProperty().get()).isNull(); // no longer the old row's cover

        latest.showTime("6 min ago"); // the old row must no longer drive the panel
        assertThat(viewModel.labelProperty().get()).isEqualTo("Listening now");
    }

    @Test
    void showsNothingWhenTheLiveSongExpiresAndNothingWasPlayed() {
        tracker.nowPlaying(mars(), NOW);
        viewModel.refresh();

        clock.now = NOW.plus(Duration.ofMinutes(4));
        viewModel.refresh();

        assertThat(viewModel.stateProperty().get()).isEqualTo(State.NOTHING);
        assertThat(viewModel.titleProperty().get()).isEmpty();
        assertThat(viewModel.labelProperty().get()).isEmpty();
    }

    @Test
    void rejectsMissingArguments() {
        GetNowPlaying getNowPlaying = new GetNowPlaying(tracker);
        BackgroundRunner runner = new BackgroundRunner(Runnable::run, Runnable::run);

        assertThatThrownBy(() -> new NowPlayingViewModel(null, recentPlays, coverLookup, runner))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new NowPlayingViewModel(getNowPlaying, null, coverLookup, runner))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new NowPlayingViewModel(getNowPlaying, recentPlays, null, runner))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(
                        () ->
                                new NowPlayingViewModel(
                                        getNowPlaying, recentPlays, coverLookup, null))
                .isInstanceOf(NullPointerException.class);
    }

    private static PlayReport mars() {
        return new PlayReport(
                "Run Away to Mars",
                "Talk",
                Optional.of("Run Away to Mars"),
                Optional.empty(),
                Optional.of(Duration.ofSeconds(204)),
                Optional.of(MARS_COVER),
                NOW,
                Optional.of("youtube-music"));
    }

    private static PlayReport badAtLove(Optional<URI> cover) {
        return new PlayReport(
                "Bad at Love",
                "Halsey",
                Optional.empty(),
                Optional.empty(),
                Optional.of(Duration.ofSeconds(181)),
                cover,
                NOW,
                Optional.of("youtube-music"));
    }

    private static RecentPlayRow row(String title, String time) {
        RecentPlay play =
                new RecentPlay(
                        NOW, title, "Keane", Optional.of("Hopes and Fears"), Optional.empty());
        return new RecentPlayRow(play, time);
    }
}
