package com.sonorune.core.ports;

import com.sonorune.core.domain.model.PlayReport;
import java.util.Collection;
import java.util.List;

/**
 * Keeps plays that couldn't be saved to the listening history yet, so they aren't lost (M8).
 *
 * <p>Web Scrobbler sends each play once and never retries (ADR 0005). If the history can't be
 * written, for example because the disk is full or the database is locked, the play is kept here
 * and saved later. This store must therefore be simpler and more robust than the database itself.
 *
 * <p>All methods block while they access storage: never call them on the JavaFX Application Thread.
 * Implementations are thread-safe.
 */
public interface PendingPlayStore {

    /**
     * Keeps a play until it can be saved. When this returns, the play is safely stored.
     *
     * @param play the play
     * @throws RepositoryException if the play can't be kept either
     */
    void add(PlayReport play);

    /**
     * Returns the plays waiting to be saved, oldest first.
     *
     * @return the waiting plays; empty if there are none
     * @throws RepositoryException if the store can't be read
     */
    List<PlayReport> findAll();

    /**
     * Forgets plays that have now been saved. Plays added in the meantime are kept.
     *
     * @param plays the plays to forget; each removes one equal waiting play
     * @throws RepositoryException if the store can't be updated
     */
    void remove(Collection<PlayReport> plays);
}
