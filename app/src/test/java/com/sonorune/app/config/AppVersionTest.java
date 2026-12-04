package com.sonorune.app.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class AppVersionTest {

    @Test
    void theBuildWroteTheVersionFromGradleProperties() {
        // The build fills the resource; a version like 0.1.0 or 0.1.0-SNAPSHOT must come out.
        assertThat(AppVersion.current()).matches("\\d+\\.\\d+\\.\\d+(-SNAPSHOT)?");
    }

    @Test
    void readsTheVersion() throws IOException {
        assertThat(AppVersion.from(stream("version=0.1.0\n"))).isEqualTo("0.1.0");
    }

    @Test
    void saysUnknownWhenTheResourceIsMissing() throws IOException {
        assertThat(AppVersion.from(null)).isEqualTo("unknown");
    }

    @Test
    void saysUnknownWhenTheBuildDidNotFillItIn() throws IOException {
        assertThat(AppVersion.from(stream("version=${version}\n"))).isEqualTo("unknown");
        assertThat(AppVersion.from(stream("other=1\n"))).isEqualTo("unknown");
    }

    private static ByteArrayInputStream stream(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }
}
