package com.sonorune.infrastructure.startup;

import java.util.Objects;

/** Start at login where it isn't offered: on other systems, or when running from source. */
final class UnavailableStartAtLogin implements StartAtLogin {

    private final Status status;

    UnavailableStartAtLogin(Status status) {
        this.status = Objects.requireNonNull(status, "status must not be null");
        if (status.isAvailable()) {
            throw new IllegalArgumentException("not an unavailable status: " + status);
        }
    }

    @Override
    public Status status() {
        return status;
    }

    @Override
    public void setEnabled(boolean enabled) {
        throw new IllegalStateException("Starting at sign-in isn't available here: " + status);
    }
}
