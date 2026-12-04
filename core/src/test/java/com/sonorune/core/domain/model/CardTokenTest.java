package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CardTokenTest {

    // Made-up tokens in GitHub's formats; not real credentials.
    private static final String FINE_GRAINED =
            "github_pat_11AAAAAAA0abcdefghijklmn_0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqr";
    private static final String CLASSIC = "ghp_0123456789abcdefghijklmnopqrstuvwxyz";

    @Test
    void acceptsGitHubsTokenFormats() {
        assertThat(CardToken.of(FINE_GRAINED).value()).isEqualTo(FINE_GRAINED);
        assertThat(CardToken.of(CLASSIC).value()).isEqualTo(CLASSIC);
    }

    @Test
    void removesWhitespaceCopiedAlongWithTheToken() {
        assertThat(CardToken.of("  " + CLASSIC + "\n").value()).isEqualTo(CLASSIC);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "   ",
                "too_short",
                "ghp_has space inside_0123456789",
                "ghp_<script>0123456789abcdef"
            })
    void rejectsTextThatIsNotAToken(String text) {
        assertThatThrownBy(() -> CardToken.of(text))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(text.isBlank() ? "\u0000" : text);
    }

    @Test
    void neverRevealsTheTokenWhenPrinted() {
        CardToken token = CardToken.of(FINE_GRAINED);

        assertThat(token.toString()).doesNotContain(FINE_GRAINED).contains("redacted");
        assertThat(String.valueOf(token)).doesNotContain("github_pat_");
    }

    @Test
    void comparesByValue() {
        assertThat(CardToken.of(CLASSIC))
                .isEqualTo(CardToken.of(" " + CLASSIC))
                .hasSameHashCodeAs(CardToken.of(CLASSIC));
        assertThat(CardToken.of(CLASSIC)).isNotEqualTo(CardToken.of(FINE_GRAINED));
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> CardToken.of(null)).isInstanceOf(NullPointerException.class);
    }
}
