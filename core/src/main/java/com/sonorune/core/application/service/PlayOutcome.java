package com.sonorune.core.application.service;

/** What {@link ListeningEventProcessor#process} or {@link PlayRecorder#record} did with a play. */
public enum PlayOutcome {

    /** The play was new and is now in the listening history. */
    SAVED,

    /**
     * The same play (same track, same start time) was already stored, for example because the
     * webhook was delivered twice. Nothing was added.
     */
    DUPLICATE,

    /**
     * The play couldn't be saved to the history now, but it is kept safely and saved later (see
     * {@link PlayRecorder}). Only {@code PlayRecorder} reports this; the processor never does.
     */
    PENDING
}
