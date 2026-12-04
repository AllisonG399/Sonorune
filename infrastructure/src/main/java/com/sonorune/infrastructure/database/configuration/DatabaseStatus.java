package com.sonorune.infrastructure.database.configuration;

import java.util.Objects;

/**
 * Whether the listening history can be used (ADR 0016).
 *
 * @param state ready, damaged, or unavailable
 * @param detail what was found, for the log; may contain file paths, so not for the window
 */
public record DatabaseStatus(State state, String detail) {

    /** The three states of the listening history. */
    public enum State {
        /** Checked, up to date, and open to reading and writing. */
        READY,
        /**
         * The file is damaged (SQLite's integrity check failed, or it isn't a database). It isn't
         * written to; new plays wait as pending plays until the user restores a backup.
         */
        DAMAGED,
        /**
         * The file can't be used right now: locked by another program, not readable, or the upgrade
         * failed. Checked again regularly; new plays wait as pending plays meanwhile.
         */
        UNAVAILABLE
    }

    /** A ready database. */
    public static final DatabaseStatus READY = new DatabaseStatus(State.READY, "ready");

    /**
     * Validates the status.
     *
     * @throws NullPointerException if an argument is null
     */
    public DatabaseStatus {
        Objects.requireNonNull(state, "state must not be null");
        Objects.requireNonNull(detail, "detail must not be null");
    }

    /** Whether the history can be read and written. */
    public boolean isReady() {
        return state == State.READY;
    }
}
