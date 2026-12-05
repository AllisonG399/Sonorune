package com.sonorune.app.ui.background;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.app.ui.background.BackgroundViewModel.CloseAction;
import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.app.ui.common.QueuedExecutor;
import com.sonorune.infrastructure.filesystem.BackgroundSettings;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Plain Java with queued executors: no JavaFX toolkit, no real tray, no settings file. */
class BackgroundViewModelTest {

    private final List<BackgroundSettings> saved = new ArrayList<>();
    private final QueuedExecutor writer = new QueuedExecutor();
    private final QueuedExecutor uiThread = new QueuedExecutor();
    private final BackgroundViewModel viewModel =
            new BackgroundViewModel(saved::add, new BackgroundRunner(writer, uiThread));

    // --- before and after loading ---

    @Test
    void asksBeforeClosingUntilTheSavedSettingsAreKnown() {
        assertThat(viewModel.runInBackgroundProperty().get()).isFalse();
        assertThat(viewModel.closeRequested()).isEqualTo(CloseAction.ASK);
    }

    @Test
    void showsTheSavedSettingWithoutSavingItAgain() {
        viewModel.loaded(BackgroundSettings.DEFAULTS.withRunInBackground(true), true);
        writer.runAll();

        assertThat(viewModel.runInBackgroundProperty().get()).isTrue();
        assertThat(saved).isEmpty();
    }

    @Test
    void explainsTheSettingWhenATrayIsAvailable() {
        viewModel.loaded(BackgroundSettings.DEFAULTS, true);

        assertThat(viewModel.trayAvailableProperty().get()).isTrue();
        assertThat(viewModel.noteProperty().get()).isEqualTo(BackgroundViewModel.AVAILABLE_NOTE);
    }

    @Test
    void explainsWhyTheSettingIsUnavailableWithoutATray() {
        viewModel.loaded(BackgroundSettings.DEFAULTS, false);

        assertThat(viewModel.trayAvailableProperty().get()).isFalse();
        assertThat(viewModel.noteProperty().get()).isEqualTo(BackgroundViewModel.UNAVAILABLE_NOTE);
    }

    // --- what starting does (ADR 0018) ---

    @Test
    void aNormalStartAlwaysOpensTheWindow() {
        viewModel.loaded(BackgroundSettings.DEFAULTS.withRunInBackground(true), true);

        assertThat(viewModel.showWindowAtStart(false)).isTrue();
    }

    @Test
    void aStartAtSignInWhileRunningInTheBackgroundStaysInTheTray() {
        viewModel.loaded(BackgroundSettings.DEFAULTS.withRunInBackground(true), true);

        assertThat(viewModel.showWindowAtStart(true)).isFalse();
    }

    @Test
    void aStartAtSignInOpensTheWindowWhenNotRunningInTheBackground() {
        viewModel.loaded(BackgroundSettings.DEFAULTS, true);

        assertThat(viewModel.showWindowAtStart(true)).isTrue();
    }

    @Test
    void aStartAtSignInOpensTheWindowWithoutATray() {
        // Without a tray there would be no way back to a hidden window.
        viewModel.loaded(BackgroundSettings.DEFAULTS.withRunInBackground(true), false);

        assertThat(viewModel.showWindowAtStart(true)).isTrue();
    }

    // --- what closing does ---

    @Test
    void byDefaultClosingAsksFirst() {
        viewModel.loaded(BackgroundSettings.DEFAULTS, true);

        assertThat(viewModel.closeRequested()).isEqualTo(CloseAction.ASK);
    }

    @Test
    void withTheSettingOnClosingHidesTheWindow() {
        viewModel.loaded(BackgroundSettings.DEFAULTS.withRunInBackground(true), true);

        assertThat(viewModel.closeRequested()).isEqualTo(CloseAction.HIDE);
        assertThat(viewModel.isRunningInBackground()).isTrue();
    }

    @Test
    void withoutATrayTheSettingCantHideTheWindow() {
        // For example, settings copied from Windows to a Linux desktop without a tray.
        viewModel.loaded(BackgroundSettings.DEFAULTS.withRunInBackground(true), false);

        assertThat(viewModel.closeRequested()).isEqualTo(CloseAction.ASK);
        assertThat(viewModel.isRunningInBackground()).isFalse();
    }

    @Test
    void withTheReminderOffClosingQuits() {
        viewModel.loaded(BackgroundSettings.DEFAULTS.withRemindOnClose(false), true);

        assertThat(viewModel.closeRequested()).isEqualTo(CloseAction.QUIT);
    }

    // --- changing the setting ---

    @Test
    void savesTheCheckboxInTheBackground() {
        viewModel.loaded(BackgroundSettings.DEFAULTS, true);

        viewModel.setRunInBackground(true);
        assertThat(saved).isEmpty(); // not on the JavaFX thread

        writer.runAll();
        assertThat(saved).containsExactly(BackgroundSettings.DEFAULTS.withRunInBackground(true));
    }

    @Test
    void keepRecordingInTheNoticeTurnsTheSettingOn() {
        viewModel.loaded(BackgroundSettings.DEFAULTS, true);

        viewModel.keepRecordingChosen(false);
        writer.runAll();

        assertThat(viewModel.runInBackgroundProperty().get()).isTrue();
        assertThat(viewModel.closeRequested()).isEqualTo(CloseAction.HIDE);
        assertThat(saved).containsExactly(BackgroundSettings.DEFAULTS.withRunInBackground(true));
    }

    @Test
    void keepRecordingWithDontRemindSavesBothChoicesOnce() {
        viewModel.loaded(BackgroundSettings.DEFAULTS, true);

        viewModel.keepRecordingChosen(true);
        writer.runAll();

        assertThat(saved)
                .containsExactly(
                        BackgroundSettings.DEFAULTS
                                .withRunInBackground(true)
                                .withRemindOnClose(false));
    }

    @Test
    void quitWithDontRemindTurnsTheReminderOff() {
        viewModel.loaded(BackgroundSettings.DEFAULTS, true);

        viewModel.quitChosen(true);
        writer.runAll();

        assertThat(saved).containsExactly(BackgroundSettings.DEFAULTS.withRemindOnClose(false));
        assertThat(viewModel.closeRequested()).isEqualTo(CloseAction.QUIT);
    }

    @Test
    void quitWithoutDontRemindChangesNothing() {
        viewModel.loaded(BackgroundSettings.DEFAULTS, true);

        viewModel.quitChosen(false);
        writer.runAll();

        assertThat(saved).isEmpty();
        assertThat(viewModel.closeRequested()).isEqualTo(CloseAction.ASK);
    }

    // --- the one-time tray notification ---

    @Test
    void theTrayHintIsShownOnlyOnceEver() {
        viewModel.loaded(BackgroundSettings.DEFAULTS.withRunInBackground(true), true);

        assertThat(viewModel.takeTrayHint()).isTrue();
        assertThat(viewModel.takeTrayHint()).isFalse();
        writer.runAll();

        assertThat(saved)
                .containsExactly(
                        BackgroundSettings.DEFAULTS.withRunInBackground(true).withTrayHintShown());
    }

    @Test
    void theTrayHintStaysHiddenAfterARestart() {
        viewModel.loaded(
                BackgroundSettings.DEFAULTS.withRunInBackground(true).withTrayHintShown(), true);

        assertThat(viewModel.takeTrayHint()).isFalse();
    }

    @Test
    void rejectsMissingArguments() {
        BackgroundRunner runner = new BackgroundRunner(writer, uiThread);

        assertThatThrownBy(() -> new BackgroundViewModel(null, runner))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new BackgroundViewModel(saved::add, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> viewModel.loaded(null, true))
                .isInstanceOf(NullPointerException.class);
    }
}
