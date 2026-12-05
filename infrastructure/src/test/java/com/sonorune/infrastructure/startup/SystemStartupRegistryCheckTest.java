package com.sonorune.infrastructure.startup;

import static org.assertj.core.api.Assertions.assertThat;

import com.sonorune.infrastructure.startup.StartAtLogin.Status;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

/**
 * Checks start at login against the real Windows registry, only when asked for ({@code ./gradlew
 * :infrastructure:test -PstartupCheck}). It uses a throwaway value name, never Sonorune's own, and
 * removes it again; the value points at a program that doesn't exist, so even one left behind would
 * start nothing.
 */
@EnabledOnOs(OS.WINDOWS)
@EnabledIfSystemProperty(named = "sonorune.startupCheck", matches = "true")
class SystemStartupRegistryCheckTest {

    @Test
    void turnsOnAndOffInTheRealRegistry() {
        String name = "Sonorune-check-" + UUID.randomUUID();
        JnaStartupRegistry registry = new JnaStartupRegistry();
        WindowsStartAtLogin setting =
                new WindowsStartAtLogin(
                        registry, name, Path.of("C:\\Sonorune-check-missing\\Sonorune.exe"));
        try {
            assertThat(setting.status()).isEqualTo(Status.OFF);

            setting.setEnabled(true);
            assertThat(registry.runValue(name)).contains(setting.command());
            assertThat(setting.status()).isEqualTo(Status.ON);

            setting.setEnabled(false);
            assertThat(registry.runValue(name)).isEmpty();
            assertThat(setting.status()).isEqualTo(Status.OFF);
        } finally {
            registry.deleteRunValue(name);
            registry.deleteApprovedValue(name);
        }
    }
}
