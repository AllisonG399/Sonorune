package com.sonorune.infrastructure.startup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.infrastructure.startup.StartAtLogin.Status;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WindowsStartAtLoginTest {

    private static final Path EXE = Path.of("C:\\Program Files\\Sonorune\\Sonorune.exe");
    private static final String COMMAND = "\"C:\\Program Files\\Sonorune\\Sonorune.exe\" --login";

    private final FakeRegistry registry = new FakeRegistry();
    private final WindowsStartAtLogin setting = new WindowsStartAtLogin(registry, "Sonorune", EXE);

    @Test
    void isOffUntilTurnedOn() {
        assertThat(setting.status()).isEqualTo(Status.OFF);
        assertThat(registry.run).isEmpty();
    }

    @Test
    void turningOnWritesTheQuotedProgramWithTheLoginArgument() {
        setting.setEnabled(true);

        assertThat(registry.run).containsEntry("Sonorune", COMMAND);
        assertThat(setting.status()).isEqualTo(Status.ON);
    }

    @Test
    void turningOffRemovesTheEntryAndWindowsRecord() {
        setting.setEnabled(true);
        registry.approved.put("Sonorune", new byte[] {2, 0, 0, 0});

        setting.setEnabled(false);

        assertThat(registry.run).isEmpty();
        assertThat(registry.approved).isEmpty();
        assertThat(setting.status()).isEqualTo(Status.OFF);
    }

    @Test
    void anEntryTurnedOffInWindowsShowsAsSuch() {
        setting.setEnabled(true);
        registry.approved.put("Sonorune", new byte[] {3, 0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8});

        assertThat(setting.status()).isEqualTo(Status.OFF_IN_WINDOWS);
    }

    @Test
    void anEntryWindowsRecordsAsOnIsOn() {
        setting.setEnabled(true);
        registry.approved.put("Sonorune", new byte[] {2, 0, 0, 0});

        assertThat(setting.status()).isEqualTo(Status.ON);
    }

    @Test
    void turningOnAgainUndoesWindowsTurningItOff() {
        setting.setEnabled(true);
        registry.approved.put("Sonorune", new byte[] {3, 0, 0, 0});

        setting.setEnabled(true);

        assertThat(registry.approved).isEmpty();
        assertThat(setting.status()).isEqualTo(Status.ON);
    }

    @Test
    void anEntryForAnotherLocationIsCorrected() {
        registry.run.put("Sonorune", "\"C:\\Old\\Sonorune.exe\" --login");

        assertThat(setting.status()).isEqualTo(Status.ON);
        assertThat(registry.run).containsEntry("Sonorune", COMMAND);
    }

    @Test
    void otherProgramsEntriesAreLeftAlone() {
        registry.run.put("OneDrive", "onedrive.exe /background");

        setting.setEnabled(true);
        setting.setEnabled(false);

        assertThat(registry.run).containsOnlyKeys("OneDrive");
    }

    @Test
    void registryFailuresReachTheCaller() {
        registry.failing = true;

        assertThatThrownBy(setting::status).isInstanceOf(StartAtLoginException.class);
        assertThatThrownBy(() -> setting.setEnabled(true))
                .isInstanceOf(StartAtLoginException.class);
    }

    @Test
    void onlyTheInstalledAppOnWindowsOffersIt() {
        assertThat(WindowsStartAtLogin.forSystem("Linux", "/opt/sonorune/bin/Sonorune").status())
                .isEqualTo(Status.NOT_WINDOWS);
        assertThat(WindowsStartAtLogin.forSystem("Mac OS X", null).status())
                .isEqualTo(Status.NOT_WINDOWS);
        assertThat(WindowsStartAtLogin.forSystem("Windows 11", null).status())
                .isEqualTo(Status.NOT_INSTALLED);
        assertThat(WindowsStartAtLogin.forSystem("Windows 11", " ").status())
                .isEqualTo(Status.NOT_INSTALLED);
        assertThat(WindowsStartAtLogin.forSystem("Windows 11", EXE.toString()))
                .isInstanceOf(WindowsStartAtLogin.class);
    }

    @Test
    void anUnavailableSettingCantBeChanged() {
        StartAtLogin fromSource = WindowsStartAtLogin.forSystem("Windows 11", null);

        assertThatThrownBy(() -> fromSource.setEnabled(true))
                .isInstanceOf(IllegalStateException.class);
        assertThat(Status.NOT_INSTALLED.isAvailable()).isFalse();
        assertThat(Status.OFF_IN_WINDOWS.isAvailable()).isTrue();
    }

    /** The two registry keys as maps. */
    private static final class FakeRegistry implements StartupRegistry {
        final Map<String, String> run = new HashMap<>();
        final Map<String, byte[]> approved = new HashMap<>();
        boolean failing;

        @Override
        public Optional<String> runValue(String name) {
            check();
            return Optional.ofNullable(run.get(name));
        }

        @Override
        public void setRunValue(String name, String command) {
            check();
            run.put(name, command);
        }

        @Override
        public void deleteRunValue(String name) {
            check();
            run.remove(name);
        }

        @Override
        public Optional<byte[]> approvedValue(String name) {
            check();
            return Optional.ofNullable(approved.get(name));
        }

        @Override
        public void deleteApprovedValue(String name) {
            check();
            approved.remove(name);
        }

        private void check() {
            if (failing) {
                throw new StartAtLoginException("Access is denied", new RuntimeException());
            }
        }
    }
}
