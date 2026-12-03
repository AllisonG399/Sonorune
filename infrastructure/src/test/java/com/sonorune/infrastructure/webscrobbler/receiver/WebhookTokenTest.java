package com.sonorune.infrastructure.webscrobbler.receiver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class WebhookTokenTest {

    private static final String VALID = "9f2c6a1be0d34c5e8f7a6b5c4d3e2f1a";

    // --- generate ---

    @Test
    void generatesThirtyTwoLowercaseHexCharacters() {
        assertThat(WebhookToken.generate().value()).matches("[0-9a-f]{32}");
    }

    @Test
    void generatesADifferentTokenEachTime() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            tokens.add(WebhookToken.generate().value());
        }

        assertThat(tokens).hasSize(100);
    }

    @Test
    void aGeneratedTokenCanBeRestoredFromItsValue() {
        WebhookToken token = WebhookToken.generate();

        assertThat(WebhookToken.of(token.value()).matches(token.value())).isTrue();
    }

    // --- of ---

    @Test
    void restoresAValidToken() {
        assertThat(WebhookToken.of(VALID).value()).isEqualTo(VALID);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "9f2c6a1b", // too short
                "9f2c6a1be0d34c5e8f7a6b5c4d3e2f1a00", // too long
                "9F2C6A1BE0D34C5E8F7A6B5C4D3E2F1A", // uppercase
                "zz2c6a1be0d34c5e8f7a6b5c4d3e2f1a", // not hex
                " 9f2c6a1be0d34c5e8f7a6b5c4d3e2f1a" // whitespace
            })
    void rejectsMalformedValuesWithoutRevealingThem(String malformed) {
        assertThatThrownBy(() -> WebhookToken.of(malformed))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("9f2c")
                .hasMessageNotContaining("9F2C");
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> WebhookToken.of(null)).isInstanceOf(NullPointerException.class);
    }

    // --- matches ---

    @Test
    void matchesItsOwnValue() {
        assertThat(WebhookToken.of(VALID).matches(VALID)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "",
                "9f2c6a1be0d34c5e8f7a6b5c4d3e2f1b", // last character differs
                "0f2c6a1be0d34c5e8f7a6b5c4d3e2f1a", // first character differs
                "9F2C6A1BE0D34C5E8F7A6B5C4D3E2F1A", // different case
                "9f2c6a1be0d34c5e8f7a6b5c4d3e2f1", // one character short
                "9f2c6a1be0d34c5e8f7a6b5c4d3e2f1a0" // one character long
            })
    void doesNotMatchAnythingElse(String candidate) {
        assertThat(WebhookToken.of(VALID).matches(candidate)).isFalse();
    }

    // --- never leaks ---

    @Test
    void toStringNeverRevealsTheToken() {
        WebhookToken token = WebhookToken.of(VALID);

        assertThat(token.toString()).doesNotContain(VALID).contains("***");
        assertThat("token is " + token).doesNotContain(VALID); // string concatenation, as in a log
    }
}
