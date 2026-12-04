package com.sonorune.core.application.service;

/** What {@link ListeningEventProcessor#process} did with a reported play. */
public enum PlayOutcome {

    /** The play was new and is now in the listening history. */
    SAVED,

    /**
     * The same play (same track, same start time) was already stored, for example because the
     * webhook was delivered twice. Nothing was added.
     */
    DUPLICATE
}
