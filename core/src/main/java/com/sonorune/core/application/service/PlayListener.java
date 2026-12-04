package com.sonorune.core.application.service;

import com.sonorune.core.domain.model.PlayReport;

/**
 * Gets told when a new play has been saved: the Observer pattern (CLAUDE.md). The Recently Played
 * view (M7) uses it to refresh, and the GitHub card (M9) to update itself.
 *
 * <p>Called on the webhook thread <em>before</em> Web Scrobbler gets its reply (ADR 0008), so
 * implementations must return quickly and hand any real work to another thread (for example {@code
 * Platform.runLater} in the UI). A listener that throws is logged and skipped; it never affects the
 * play, which is already saved, or the reply.
 */
@FunctionalInterface
public interface PlayListener {

    /**
     * A new play was saved. Not called for duplicates.
     *
     * @param play the play as reported
     */
    void playSaved(PlayReport play);
}
