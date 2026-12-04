package com.sonorune.app.ui.githubcard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.app.ui.common.QueuedExecutor;
import com.sonorune.core.domain.model.CardDestination;
import com.sonorune.core.domain.model.CardSetup;
import com.sonorune.core.domain.model.CardStatus;
import com.sonorune.core.domain.model.CardStatus.State;
import com.sonorune.core.domain.model.CardToken;
import com.sonorune.core.ports.CardTokenStoreException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Plain Java with queued executors: no JavaFX, no keyring, no files, no browser. */
class GitHubCardViewModelTest {

    private static final Instant NOW = Instant.parse("2026-12-04T15:00:00Z");
    // Made up; not a real credential.
    private static final String TOKEN = "github_pat_FAKE_token_for_tests_0123456789abcdefgh";
    private static final CardDestination DESTINATION =
            CardDestination.of("AllisonG399", "AllisonG399");

    private final FakeActions actions = new FakeActions();
    private final QueuedExecutor worker = new QueuedExecutor();
    private final QueuedExecutor uiThread = new QueuedExecutor();
    private final GitHubCardViewModel viewModel =
            new GitHubCardViewModel(
                    actions,
                    new BackgroundRunner(worker, uiThread),
                    Clock.fixed(NOW, ZoneOffset.UTC));

    // --- loading ---

    @Test
    void startsOffWithNoToken() {
        assertThat(viewModel.enabledProperty().get()).isFalse();
        assertThat(viewModel.tokenSavedProperty().get()).isFalse();
        assertThat(viewModel.tokenMessageProperty().get()).isEqualTo(GitHubCardViewModel.NO_TOKEN);
    }

    @Test
    void showsTheSavedSettingsWithoutSavingThemAgain() {
        viewModel.loaded(new CardSetup(true, Optional.of(DESTINATION)), true);
        finishBackgroundWork();

        assertThat(viewModel.enabledProperty().get()).isTrue();
        assertThat(viewModel.ownerProperty().get()).isEqualTo("AllisonG399");
        assertThat(viewModel.pathProperty().get()).isEqualTo("assets/currently-listening.svg");
        assertThat(viewModel.tokenMessageProperty().get())
                .isEqualTo(GitHubCardViewModel.TOKEN_SAVED);
        assertThat(actions.applied).isEmpty();
    }

    @Test
    void explainsATokenStoreThatCantBeRead() {
        viewModel.tokenUnreadable(
                "Couldn't read the GitHub token from the system's secure storage.");

        assertThat(viewModel.tokenMessageProperty().get()).contains("secure storage");
    }

    // --- turning it on and choosing the repository ---

    @Test
    void savesTurningTheCardOnInTheBackground() {
        viewModel.loaded(new CardSetup(false, Optional.of(DESTINATION)), true);

        viewModel.setEnabled(true);
        assertThat(actions.applied).isEmpty(); // not on the JavaFX thread
        finishBackgroundWork();

        assertThat(actions.applied).containsExactly(new CardSetup(true, Optional.of(DESTINATION)));
    }

    @Test
    void savesAValidRepository() {
        assertThat(viewModel.saveRepository(" AllisonG399 ", "AllisonG399", "", "")).isTrue();
        finishBackgroundWork();

        assertThat(actions.applied).containsExactly(new CardSetup(false, Optional.of(DESTINATION)));
        assertThat(viewModel.repositoryMessageProperty().get()).isEqualTo("Saved.");
        assertThat(viewModel.branchProperty().get()).isEqualTo("main"); // the default
    }

    @Test
    void explainsAnInvalidRepositoryAndSavesNothing() {
        assertThat(viewModel.saveRepository("../evil", "repo", "", "")).isFalse();
        finishBackgroundWork();

        assertThat(actions.applied).isEmpty();
        assertThat(viewModel.repositoryMessageProperty().get()).startsWith("Not a GitHub user");
    }

    @Test
    void reportsSettingsThatCantBeSaved() {
        actions.failApply = true;

        viewModel.saveRepository("AllisonG399", "AllisonG399", "", "");
        finishBackgroundWork();

        assertThat(viewModel.repositoryMessageProperty().get()).contains("Couldn't save");
    }

    // --- the token ---

    @Test
    void savesAPastedTokenInTheBackground() {
        assertThat(viewModel.saveToken("  " + TOKEN + "\n")).isTrue();
        assertThat(actions.savedToken).isNull();
        finishBackgroundWork();

        assertThat(actions.savedToken).isEqualTo(CardToken.of(TOKEN));
        assertThat(viewModel.tokenSavedProperty().get()).isTrue();
        assertThat(viewModel.tokenMessageProperty().get())
                .isEqualTo(GitHubCardViewModel.TOKEN_SAVED);
    }

    @Test
    void refusesTextThatIsNotATokenWithoutEchoingIt() {
        assertThat(viewModel.saveToken("my password 123")).isFalse();
        finishBackgroundWork();

        assertThat(actions.savedToken).isNull();
        assertThat(viewModel.tokenMessageProperty().get())
                .contains("doesn't look like a GitHub token")
                .doesNotContain("my password");
    }

    @Test
    void neverShowsTheTokenAnywhere() {
        viewModel.saveToken(TOKEN);
        finishBackgroundWork();

        assertThat(viewModel.tokenMessageProperty().get()).doesNotContain(TOKEN);
        assertThat(viewModel.statusProperty().get()).doesNotContain(TOKEN);
    }

    @Test
    void explainsATokenThatCantBeSaved() {
        actions.tokenFailure =
                new CardTokenStoreException(
                        "Couldn't save the GitHub token in the system's secure storage");

        viewModel.saveToken(TOKEN);
        finishBackgroundWork();

        assertThat(viewModel.tokenSavedProperty().get()).isFalse();
        assertThat(viewModel.tokenMessageProperty().get())
                .startsWith("Couldn't save the GitHub token");
    }

    @Test
    void removesTheToken() {
        viewModel.loaded(CardSetup.OFF, true);

        viewModel.removeToken();
        finishBackgroundWork();

        assertThat(actions.removedToken).isTrue();
        assertThat(viewModel.tokenSavedProperty().get()).isFalse();
        assertThat(viewModel.tokenMessageProperty().get()).isEqualTo(GitHubCardViewModel.NO_TOKEN);
    }

    // --- status, publishing, preview, help ---

    @Test
    void describesEachStatusInPlainWords() {
        viewModel.statusChanged(status(State.OFF, "", null, null));
        assertThat(viewModel.statusProperty().get()).isEqualTo("Off. Your card isn't published.");

        viewModel.statusChanged(status(State.PUBLISHED, "", NOW.minusSeconds(600), null));
        assertThat(viewModel.statusProperty().get()).isEqualTo("Published at 14:50.");
        assertThat(viewModel.problemProperty().get()).isFalse();

        viewModel.statusChanged(
                status(State.PUBLISHED, "", Instant.parse("2026-12-03T21:14:00Z"), null));
        assertThat(viewModel.statusProperty().get()).isEqualTo("Published on Dec 3 at 21:14.");

        viewModel.statusChanged(
                status(
                        State.RETRYING,
                        "Couldn't reach GitHub; Sonorune tries again later.",
                        null,
                        NOW.plusSeconds(600)));
        assertThat(viewModel.statusProperty().get()).endsWith("Next try at 15:10.");
        assertThat(viewModel.problemProperty().get()).isTrue();

        viewModel.statusChanged(status(State.STOPPED, "GitHub rejected the token.", null, null));
        assertThat(viewModel.statusProperty().get())
                .isEqualTo("Stopped: GitHub rejected the token.");

        viewModel.statusChanged(
                status(State.NEEDS_SETUP, "Save a GitHub token to publish the card.", null, null));
        assertThat(viewModel.statusProperty().get())
                .isEqualTo("Save a GitHub token to publish the card.");
    }

    @Test
    void publishesNowOnRequest() {
        viewModel.publishNow();

        assertThat(actions.publishedNow).isTrue();
        assertThat(viewModel.statusProperty().get()).isEqualTo("Publishing…");
    }

    @Test
    void opensThePreviewOnceItIsDrawn() {
        viewModel.openPreview();
        assertThat(actions.opened).isEmpty();
        finishBackgroundWork();

        assertThat(actions.opened).containsExactly(Path.of("preview.svg").toUri());
    }

    @Test
    void explainsAPreviewThatCantBeDrawn() {
        actions.failPreview = true;

        viewModel.openPreview();
        finishBackgroundWork();

        assertThat(actions.opened).isEmpty();
        assertThat(viewModel.statusProperty().get()).startsWith("Couldn't draw the preview");
    }

    @Test
    void opensGitHubsTokenPage() {
        viewModel.openTokenHelp();

        assertThat(actions.opened)
                .containsExactly(
                        URI.create("https://github.com/settings/personal-access-tokens/new"));
    }

    @Test
    void rejectsMissingArguments() {
        BackgroundRunner runner = new BackgroundRunner(worker, uiThread);
        Clock clock = Clock.systemUTC();

        assertThatThrownBy(() -> new GitHubCardViewModel(null, runner, clock))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new GitHubCardViewModel(actions, null, clock))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new GitHubCardViewModel(actions, runner, null))
                .isInstanceOf(NullPointerException.class);
    }

    // --- helpers ---

    private void finishBackgroundWork() {
        worker.runAll();
        uiThread.runAll();
    }

    private static CardStatus status(
            State state, String message, Instant publishedAt, Instant next) {
        return new CardStatus(
                state, message, Optional.ofNullable(publishedAt), Optional.ofNullable(next));
    }

    private static final class FakeActions implements GitHubCardActions {
        final List<CardSetup> applied = new ArrayList<>();
        final List<URI> opened = new ArrayList<>();
        CardToken savedToken;
        boolean removedToken;
        boolean publishedNow;
        boolean failApply;
        boolean failPreview;
        RuntimeException tokenFailure;

        @Override
        public void apply(CardSetup setup) {
            if (failApply) {
                throw new IllegalStateException("disk full");
            }
            applied.add(setup);
        }

        @Override
        public void saveToken(CardToken token) {
            if (tokenFailure != null) {
                throw tokenFailure;
            }
            savedToken = token;
        }

        @Override
        public void removeToken() {
            removedToken = true;
        }

        @Override
        public void publishNow() {
            publishedNow = true;
        }

        @Override
        public Path renderPreview() {
            if (failPreview) {
                throw new IllegalStateException("history closed");
            }
            return Path.of("preview.svg");
        }

        @Override
        public void open(URI uri) {
            opened.add(uri);
        }
    }
}
