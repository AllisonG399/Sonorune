package com.sonorune.infrastructure.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CardTextTest {

    @Test
    void escapesTheFiveXmlSpecialCharacters() {
        assertThat(CardText.escape("Tom & Jerry <3 \"quoted\" 'single'"))
                .isEqualTo("Tom &amp; Jerry &lt;3 &quot;quoted&quot; &apos;single&apos;");
    }

    @Test
    void leavesShortTextAlone() {
        assertThat(CardText.truncate("Hero", 34)).isEqualTo("Hero");
        assertThat(CardText.truncate("  Hero  ", 34)).isEqualTo("Hero");
    }

    @Test
    void cutsLongTextLikeTheOriginalCard() {
        // From the original card: 34 characters at most, ending in "...".
        assertThat(CardText.truncate("The Night Belongs To You (TNDNBTG/Euclid/Jaws mashup)", 34))
                .isEqualTo("The Night Belongs To You (TNDNB...")
                .hasSize(34);
    }

    @Test
    void neverCutsAnEmojiInHalf() {
        String title = "🎵".repeat(10); // each is two UTF-16 units

        String cut = CardText.truncate(title, 6);

        assertThat(cut).isEqualTo("🎵🎵🎵...");
        assertThat(cut.codePoints().noneMatch(c -> c >= 0xD800 && c <= 0xDFFF))
                .isTrue(); // no lone halves
    }

    @Test
    void doesNotLeaveASpaceBeforeTheEllipsis() {
        assertThat(CardText.truncate("Somewhere Only We Know", 13)).isEqualTo("Somewhere...");
    }

    @Test
    void removesCharactersXmlDoesNotAllow() {
        assertThat(CardText.removeInvalidXml("Bad\u0000 at\u0007 Love￿")).isEqualTo("Bad at Love");
        assertThat(CardText.removeInvalidXml("tab\tstays")).isEqualTo("tab\tstays");
        assertThat(CardText.removeInvalidXml("lone \uD800 surrogate")).isEqualTo("lone  surrogate");
    }

    @Test
    void preparesTextForTheSvgInTheRightOrder() {
        // Cut first, then escape: "&" must not be cut into "&am...".
        assertThat(CardText.forSvg("A & B & C & D", 9)).isEqualTo("A &amp; B...");
    }

    @Test
    void buildsAYouTubeMusicSearch() {
        assertThat(CardText.youTubeMusicSearch("Bad at Love", "Halsey & Co"))
                .isEqualTo("https://music.youtube.com/search?q=Bad+at+Love+Halsey+%26+Co");
    }

    @Test
    void refusesALimitTooShortForTheEllipsis() {
        assertThatThrownBy(() -> CardText.truncate("Hero", 3))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
