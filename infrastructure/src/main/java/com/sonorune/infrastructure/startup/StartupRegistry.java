package com.sonorune.infrastructure.startup;

import java.util.Optional;

/**
 * The two registry places start at login uses, under {@code HKEY_CURRENT_USER}: the {@code Run}
 * key, which Windows reads at sign-in, and the {@code StartupApproved\Run} key, where Windows'
 * Startup apps settings record an entry the user turned off. An interface, so tests use a fake.
 *
 * <p>Failures throw {@link StartAtLoginException}.
 */
interface StartupRegistry {

    /** The command of a {@code Run} value, or empty if there is none. */
    Optional<String> runValue(String name);

    /** Writes a {@code Run} value. */
    void setRunValue(String name, String command);

    /** Deletes a {@code Run} value, if it exists. */
    void deleteRunValue(String name);

    /** Windows' on/off record for a {@code Run} value, or empty if there is none. */
    Optional<byte[]> approvedValue(String name);

    /** Deletes Windows' on/off record for a {@code Run} value, if it exists. */
    void deleteApprovedValue(String name);
}
