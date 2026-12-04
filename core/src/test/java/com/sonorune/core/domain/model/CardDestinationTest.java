package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CardDestinationTest {

    @Test
    void usesTheOriginalCardsFileAndMainByDefault() {
        CardDestination destination = CardDestination.of("AllisonG399", "AllisonG399");

        assertThat(destination.path()).isEqualTo("assets/currently-listening.svg");
        assertThat(destination.branch()).isEqualTo("main");
        assertThat(destination)
                .hasToString("AllisonG399/AllisonG399/assets/currently-listening.svg on main");
    }

    @Test
    void removesWhitespaceCopiedAlong() {
        CardDestination destination =
                new CardDestination(
                        " AllisonG399 ", "AllisonG399\n", " assets/card.svg ", " main ");

        assertThat(destination)
                .isEqualTo(
                        new CardDestination(
                                "AllisonG399", "AllisonG399", "assets/card.svg", "main"));
    }

    @Test
    void acceptsCommonNames() {
        new CardDestination(
                "my-org", "my.profile_repo-2", "folder with space/card.svg", "feature/new-card");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "-starts",
                "ends-",
                "has space",
                "has/slash",
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
            }) // the last: 40 characters, one too many
    void rejectsAnInvalidOwner(String owner) {
        assertThatThrownBy(() -> CardDestination.of(owner, "repo"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ".", "..", "has space", "has/slash", "a?b"})
    void rejectsAnInvalidRepository(String repository) {
        assertThatThrownBy(() -> CardDestination.of("owner", repository))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "/absolute.svg",
                "folder/",
                "../outside.svg",
                "a/../b.svg",
                "a//b.svg",
                "back\\slash.svg",
                "a?b.svg",
                "./card.svg"
            })
    void rejectsAPathThatCouldLeadElsewhere(String path) {
        assertThatThrownBy(() -> new CardDestination("owner", "repo", path, "main"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/main", "main/", "a//b", "a..b", "has space", "a?b"})
    void rejectsAnInvalidBranch(String branch) {
        assertThatThrownBy(() -> new CardDestination("owner", "repo", "card.svg", branch))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNulls() {
        assertThatThrownBy(() -> new CardDestination(null, "r", "p", "b"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new CardDestination("o", null, "p", "b"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new CardDestination("o", "r", null, "b"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new CardDestination("o", "r", "p", null))
                .isInstanceOf(NullPointerException.class);
    }
}
