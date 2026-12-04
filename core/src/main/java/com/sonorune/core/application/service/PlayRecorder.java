package com.sonorune.core.application.service;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.ports.PendingPlayStore;
import com.sonorune.core.ports.RepositoryException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Records plays so that none is lost (M8): saves each play to the listening history and, if that
 * fails, keeps it in a {@link PendingPlayStore} to save later.
 *
 * <p>Web Scrobbler sends each play once and never retries (ADR 0005), so a play that can't be saved
 * right now must not simply be dropped. {@link #retryPending()} saves the waiting plays once the
 * history works again: at startup and regularly while Sonorune runs. A retried play keeps its
 * original start time, so it lands in the right place in the history, and duplicates are recognised
 * as usual. Listeners are told about it like about any new play.
 *
 * <p>Thread-safe: plays are recorded on webhook threads while retries run on a background thread.
 */
public final class PlayRecorder {

    private static final Logger LOG = LoggerFactory.getLogger(PlayRecorder.class);

    private final ListeningEventProcessor processor;
    private final PendingPlayStore pending;
    private final Object retryLock = new Object();

    /**
     * Creates the recorder.
     *
     * @param processor saves plays to the listening history
     * @param pending keeps plays that couldn't be saved yet
     * @throws NullPointerException if an argument is null
     */
    public PlayRecorder(ListeningEventProcessor processor, PendingPlayStore pending) {
        this.processor = Objects.requireNonNull(processor, "processor must not be null");
        this.pending = Objects.requireNonNull(pending, "pending store must not be null");
    }

    /**
     * Records a play.
     *
     * @param play the play
     * @return {@link PlayOutcome#SAVED} or {@link PlayOutcome#DUPLICATE} if the history was
     *     written, {@link PlayOutcome#PENDING} if the play was kept to be saved later
     * @throws RepositoryException if the play could neither be saved nor kept: then it is lost
     * @throws InvalidMetadataException if the play's metadata is unusable (keeping it wouldn't
     *     help)
     * @throws NullPointerException if {@code play} is null
     */
    public PlayOutcome record(PlayReport play) {
        Objects.requireNonNull(play, "play must not be null");
        try {
            return processor.process(play);
        } catch (RepositoryException saveFailure) {
            try {
                pending.add(play);
            } catch (RepositoryException keepFailure) {
                keepFailure.addSuppressed(saveFailure);
                throw keepFailure;
            }
            LOG.warn(
                    "Couldn't save the play of \"{}\" by {} to the history; kept it and will try"
                            + " again later",
                    play.trackTitle(),
                    play.artistName(),
                    saveFailure);
            return PlayOutcome.PENDING;
        }
    }

    /**
     * Saves the plays waiting in the pending store, oldest first. Stops at the first storage
     * failure, because the history is evidently still unavailable; the rest stay waiting. Never
     * throws: failures are logged and the plays stay safe for the next try.
     */
    public void retryPending() {
        synchronized (retryLock) {
            List<PlayReport> waiting;
            try {
                waiting = pending.findAll();
            } catch (RepositoryException e) {
                LOG.error("Couldn't read the plays waiting to be saved; will try again later", e);
                return;
            }
            if (waiting.isEmpty()) {
                return;
            }
            List<PlayReport> done = new ArrayList<>();
            for (PlayReport play : waiting) {
                try {
                    processor.process(play);
                    done.add(play);
                } catch (RepositoryException e) {
                    LOG.warn(
                            "The history still can't be written; {} play(s) keep waiting",
                            waiting.size() - done.size(),
                            e);
                    break;
                } catch (InvalidMetadataException e) {
                    // Can't happen for a valid PlayReport; retrying would never help.
                    LOG.error("Dropped a waiting play that can't be saved: {}", e.getMessage());
                    done.add(play);
                }
            }
            if (done.isEmpty()) {
                return;
            }
            try {
                pending.remove(done);
                LOG.info("Saved {} play(s) that had been waiting", done.size());
            } catch (RepositoryException e) {
                // They are in the history now; a later retry finds them as duplicates.
                LOG.warn("Saved the waiting plays but couldn't clear them; harmless duplicates", e);
            }
        }
    }
}
