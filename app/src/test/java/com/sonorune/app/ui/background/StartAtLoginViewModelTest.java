package com.sonorune.app.ui.background;

import static org.assertj.core.api.Assertions.assertThat;

import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.app.ui.common.QueuedExecutor;
import com.sonorune.infrastructure.startup.StartAtLogin;
import com.sonorune.infrastructure.startup.StartAtLogin.Status;
import com.sonorune.infrastructure.startup.StartAtLoginException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Plain Java with queued executors and a fake setting: no JavaFX toolkit, no registry. */
class StartAtLoginViewModelTest {

    private final FakeSetting setting = new FakeSetting();
    private final QueuedExecutor worker = new QueuedExecutor();
    private final QueuedExecutor uiThread = new QueuedExecutor();
    private final StartAtLoginViewModel viewModel =
            new StartAtLoginViewModel(setting, new BackgroundRunner(worker, uiThread));

    @Test
    void showsNothingChangeableUntilLoaded() {
        assertThat(viewModel.enabledProperty().get()).isFalse();
        assertThat(viewModel.availableProperty().get()).isFalse();
    }

    @Test
    void showsTheSettingFromWindows() {
        setting.status = Status.ON;

        load();

        assertThat(viewModel.enabledProperty().get()).isTrue();
        assertThat(viewModel.availableProperty().get()).isTrue();
        assertThat(viewModel.noteProperty().get()).isEqualTo(StartAtLoginViewModel.AVAILABLE_NOTE);
        assertThat(setting.changes).isEmpty(); // showing isn't changing
    }

    @Test
    void checkingTheBoxTurnsItOnInWindows() {
        load();

        viewModel.setEnabled(true);
        settle();

        assertThat(setting.changes).containsExactly(true);
        assertThat(viewModel.enabledProperty().get()).isTrue();
    }

    @Test
    void uncheckingTheBoxTurnsItOff() {
        setting.status = Status.ON;
        load();

        viewModel.setEnabled(false);
        settle();

        assertThat(setting.changes).containsExactly(false);
        assertThat(setting.status).isEqualTo(Status.OFF);
    }

    @Test
    void explainsAnEntryTurnedOffInWindows() {
        setting.status = Status.OFF_IN_WINDOWS;

        load();

        assertThat(viewModel.enabledProperty().get()).isFalse();
        assertThat(viewModel.availableProperty().get()).isTrue();
        assertThat(viewModel.noteProperty().get())
                .isEqualTo(StartAtLoginViewModel.OFF_IN_WINDOWS_NOTE);
    }

    @Test
    void isUnavailableWhenRunningFromSource() {
        setting.status = Status.NOT_INSTALLED;

        load();

        assertThat(viewModel.availableProperty().get()).isFalse();
        assertThat(viewModel.noteProperty().get())
                .isEqualTo(StartAtLoginViewModel.NOT_INSTALLED_NOTE);
    }

    @Test
    void isUnavailableOnOtherSystems() {
        setting.status = Status.NOT_WINDOWS;

        load();

        assertThat(viewModel.availableProperty().get()).isFalse();
        assertThat(viewModel.noteProperty().get())
                .isEqualTo(StartAtLoginViewModel.NOT_WINDOWS_NOTE);
    }

    @Test
    void aFailedChangeGoesBackAndSaysWhy() {
        load();
        setting.failing = true;

        viewModel.setEnabled(true);
        settle();

        assertThat(viewModel.enabledProperty().get()).isFalse();
        assertThat(viewModel.noteProperty().get())
                .startsWith("Windows refused.")
                .contains("Nothing was changed");
        assertThat(setting.changes).isEmpty(); // and going back changed nothing either
    }

    @Test
    void anUnreadableSettingCantBeChanged() {
        setting.failing = true;

        load();

        assertThat(viewModel.availableProperty().get()).isFalse();
        assertThat(viewModel.noteProperty().get()).isEqualTo(StartAtLoginViewModel.UNREADABLE_NOTE);
    }

    private void load() {
        viewModel.load();
        settle();
    }

    private void settle() {
        worker.runAll();
        uiThread.runAll();
    }

    private static final class FakeSetting implements StartAtLogin {
        Status status = Status.OFF;
        final List<Boolean> changes = new ArrayList<>();
        boolean failing;

        @Override
        public Status status() {
            fail();
            return status;
        }

        @Override
        public void setEnabled(boolean enabled) {
            fail();
            changes.add(enabled);
            status = enabled ? Status.ON : Status.OFF;
        }

        private void fail() {
            if (failing) {
                throw new StartAtLoginException("Windows refused", new RuntimeException());
            }
        }
    }
}
