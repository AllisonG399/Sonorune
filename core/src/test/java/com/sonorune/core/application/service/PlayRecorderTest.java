package com.sonorune.core.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.ports.PendingPlayStore;
import com.sonorune.core.ports.RepositoryException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PlayRecorderTest {

    private static final Instant START = Instant.ofEpochSecond(1_796_317_758L);

    private final InMemoryRepositories repositories = new InMemoryRepositories();
    private final ListeningEventProcessor processor = repositories.processor();
    private final FakePending pending = new FakePending();
    private final PlayRecorder recorder = new PlayRecorder(processor, pending);
    private final List<String> toldListeners = new ArrayList<>();

    {
        processor.addListener(play -> toldListeners.add(play.trackTitle()));
    }

    // --- recording ---

    @Test
    void savesAPlayToTheHistory() {
        assertThat(recorder.record(play("Hero", START))).isEqualTo(PlayOutcome.SAVED);

        assertThat(repositories.events.saved).hasSize(1);
        assertThat(pending.waiting).isEmpty();
    }

    @Test
    void reportsADuplicateAsBefore() {
        recorder.record(play("Hero", START));

        assertThat(recorder.record(play("Hero", START))).isEqualTo(PlayOutcome.DUPLICATE);
        assertThat(pending.waiting).isEmpty();
    }

    @Test
    void keepsAPlayThatCantBeSavedNow() {
        repositories.events.failAllSaves = true;

        assertThat(recorder.record(play("Hero", START))).isEqualTo(PlayOutcome.PENDING);

        assertThat(pending.waiting).containsExactly(play("Hero", START));
        assertThat(toldListeners).isEmpty(); // not in the history yet
    }

    @Test
    void reportsAPlayThatCanNeitherBeSavedNorKept() {
        repositories.events.failAllSaves = true;
        pending.failAdds = true;

        assertThatThrownBy(() -> recorder.record(play("Hero", START)))
                .isInstanceOf(RepositoryException.class)
                .satisfies(e -> assertThat(e.getSuppressed()).hasSize(1)); // both causes kept
    }

    // --- retrying ---

    @Test
    void savesWaitingPlaysOnceTheHistoryWorksAgain() {
        repositories.events.failAllSaves = true;
        recorder.record(play("Hero", START));
        recorder.record(play("Chokehold", START.plusSeconds(300)));

        repositories.events.failAllSaves = false;
        recorder.retryPending();

        assertThat(repositories.events.saved)
                .extracting(saved -> saved.playedAt())
                .containsExactly(START, START.plusSeconds(300)); // original start times
        assertThat(pending.waiting).isEmpty();
        assertThat(toldListeners).containsExactly("Hero", "Chokehold"); // the window updates
    }

    @Test
    void keepsWaitingWhileTheHistoryIsStillUnavailable() {
        repositories.events.failAllSaves = true;
        recorder.record(play("Hero", START));
        recorder.record(play("Chokehold", START.plusSeconds(300)));

        recorder.retryPending();

        assertThat(pending.waiting).hasSize(2);
        assertThat(pending.removeCalls).isZero();
    }

    @Test
    void keepsTheRestWhenTheHistoryFailsPartWayThrough() {
        repositories.events.failAllSaves = true;
        recorder.record(play("Hero", START));
        recorder.record(play("Chokehold", START.plusSeconds(300)));
        repositories.events.failAllSaves = false;
        repositories.events.failOnceThisManyAreSaved = 1; // the first save works, then it fails

        recorder.retryPending();

        assertThat(repositories.events.saved).hasSize(1);
        assertThat(pending.waiting).containsExactly(play("Chokehold", START.plusSeconds(300)));
    }

    @Test
    void forgetsAWaitingPlayThatWasAlreadySaved() {
        recorder.record(play("Hero", START)); // saved normally
        pending.waiting.add(play("Hero", START)); // and also waiting, e.g. after a crash

        recorder.retryPending();

        assertThat(pending.waiting).isEmpty();
        assertThat(repositories.events.saved).hasSize(1); // no second copy
    }

    @Test
    void aSavedPlayThatCantBeClearedIsRecognisedAsADuplicateNextTime() {
        repositories.events.failAllSaves = true;
        recorder.record(play("Hero", START));
        repositories.events.failAllSaves = false;
        pending.failRemoves = true;

        recorder.retryPending(); // saved, but the pending file can't be cleared
        pending.failRemoves = false;
        recorder.retryPending(); // the next try finds it already saved

        assertThat(repositories.events.saved).hasSize(1); // no second copy
        assertThat(pending.waiting).isEmpty();
    }

    @Test
    void aWaitingPlayThatCanNeverBeSavedDoesNotBlockTheOthers() {
        repositories.events.failAllSaves = true;
        recorder.record(play("Hero", START));
        recorder.record(play("Chokehold", START.plusSeconds(300)));
        repositories.events.failAllSaves = false;
        repositories.artists.rejectedName = "Someone"; // every play here has this artist

        recorder.retryPending();

        assertThat(pending.waiting).isEmpty(); // dropped and logged, not retried forever
    }

    @Test
    void survivesAStoreThatCantBeRead() {
        pending.failReads = true;

        recorder.retryPending(); // logs; doesn't throw

        assertThat(repositories.events.saved).isEmpty();
    }

    @Test
    void doesNothingWhenNothingIsWaiting() {
        recorder.retryPending();

        assertThat(pending.removeCalls).isZero();
    }

    @Test
    void rejectsMissingArguments() {
        assertThatThrownBy(() -> new PlayRecorder(null, pending))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new PlayRecorder(processor, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> recorder.record(null)).isInstanceOf(NullPointerException.class);
    }

    private static PlayReport play(String title, Instant playedAt) {
        return new PlayReport(
                title,
                "Someone",
                Optional.empty(),
                Optional.empty(),
                Optional.of(Duration.ofSeconds(200)),
                Optional.empty(),
                playedAt,
                Optional.of("youtube-music"));
    }

    /** A pending store in memory that can be told to fail. */
    private static final class FakePending implements PendingPlayStore {
        final List<PlayReport> waiting = new ArrayList<>();
        boolean failAdds;
        boolean failReads;
        boolean failRemoves;
        int removeCalls;

        @Override
        public void add(PlayReport play) {
            if (failAdds) {
                throw new RepositoryException("can't write the pending file (simulated)");
            }
            waiting.add(play);
        }

        @Override
        public List<PlayReport> findAll() {
            if (failReads) {
                throw new RepositoryException("can't read the pending file (simulated)");
            }
            return List.copyOf(waiting);
        }

        @Override
        public void remove(Collection<PlayReport> plays) {
            removeCalls++;
            if (failRemoves) {
                throw new RepositoryException("can't rewrite the pending file (simulated)");
            }
            plays.forEach(waiting::remove);
        }
    }
}
