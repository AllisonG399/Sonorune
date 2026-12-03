package com.sonorune.core.ports;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;

class RepositoryExceptionTest {

    @Test
    void isUnchecked() {
        assertThat(new RepositoryException("x", new IOException()))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void keepsTheMessageWithoutACause() {
        assertThat(new RepositoryException("track 7 does not exist"))
                .hasMessage("track 7 does not exist")
                .hasNoCause();
    }

    @Test
    void keepsTheMessageAndCause() {
        IOException cause = new IOException("disk full");

        assertThat(new RepositoryException("could not save listening event", cause))
                .hasMessage("could not save listening event")
                .hasCause(cause);
    }
}
