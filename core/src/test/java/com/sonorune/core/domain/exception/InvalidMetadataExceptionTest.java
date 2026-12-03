package com.sonorune.core.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class InvalidMetadataExceptionTest {

    @Test
    void isUnchecked() {
        // Locks in the design decision: callers are not forced to declare or catch it.
        assertThat(new InvalidMetadataException("x")).isInstanceOf(RuntimeException.class);
    }

    @Test
    void keepsTheMessage() {
        assertThat(new InvalidMetadataException("track title must not be blank"))
                .hasMessage("track title must not be blank")
                .hasNoCause();
    }

    @Test
    void keepsTheMessageAndCause() {
        IllegalArgumentException cause = new IllegalArgumentException("name must not be blank");

        assertThat(new InvalidMetadataException("artist is invalid", cause))
                .hasMessage("artist is invalid")
                .hasCause(cause);
    }
}
