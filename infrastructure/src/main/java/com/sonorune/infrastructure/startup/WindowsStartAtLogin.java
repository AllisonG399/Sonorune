package com.sonorune.infrastructure.startup;

import java.nio.file.Path;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Start at login on Windows (ADR 0018): a value named {@value #VALUE_NAME} under the user's {@code
 * HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Run} key, holding {@code "C:\Program
 * Files\Sonorune\Sonorune.exe" --login}. No administrator rights are needed, and only the signed-in
 * user is affected.
 *
 * <p>Windows' Startup apps settings (and Task Manager) turn an entry off without deleting it, by
 * recording it under {@code StartupApproved\Run}. Sonorune shows that as off, and turning the
 * setting on in Sonorune removes that record, so the entry runs again.
 */
public final class WindowsStartAtLogin implements StartAtLogin {

    /** The name of Sonorune's value in the {@code Run} key. */
    public static final String VALUE_NAME = "Sonorune";

    private static final Logger LOG = LoggerFactory.getLogger(WindowsStartAtLogin.class);

    private final StartupRegistry registry;
    private final String valueName;
    private final String command;

    /**
     * Creates the setting; package-private for tests.
     *
     * @param registry where the values are kept
     * @param valueName the name of Sonorune's value ({@value #VALUE_NAME}; another in checks)
     * @param executable the installed {@code Sonorune.exe}, as a full path
     */
    WindowsStartAtLogin(StartupRegistry registry, String valueName, Path executable) {
        this.registry = Objects.requireNonNull(registry, "registry must not be null");
        this.valueName = Objects.requireNonNull(valueName, "value name must not be null");
        // As given: jpackage's launcher always passes the full path. (Not toAbsolutePath(): on
        // other systems, where the tests also run, a Windows path counts as relative.)
        this.command = "\"" + executable + "\" " + LOGIN_ARGUMENT;
    }

    /**
     * Chooses the setting for a system; package-private for tests.
     *
     * @param osName the {@code os.name} system property
     * @param appPath the {@code jpackage.app-path} system property, which jpackage's launcher sets
     *     to {@code Sonorune.exe}; null when running from source
     * @return the Windows setting, or one that isn't available
     */
    static StartAtLogin forSystem(String osName, String appPath) {
        if (!osName.startsWith("Windows")) {
            return new UnavailableStartAtLogin(Status.NOT_WINDOWS);
        }
        if (appPath == null || appPath.isBlank()) {
            return new UnavailableStartAtLogin(Status.NOT_INSTALLED);
        }
        return new WindowsStartAtLogin(new JnaStartupRegistry(), VALUE_NAME, Path.of(appPath));
    }

    /** The command Windows runs at sign-in; package-private for tests. */
    String command() {
        return command;
    }

    @Override
    public Status status() {
        String current = registry.runValue(valueName).orElse(null);
        if (current == null) {
            return Status.OFF;
        }
        if (!current.equals(command)) {
            // For example, Sonorune was installed somewhere else before: start this one.
            registry.setRunValue(valueName, command);
            LOG.info("Updated Sonorune's startup entry to start {}", command);
        }
        boolean offInWindows = registry.approvedValue(valueName).map(this::turnedOff).orElse(false);
        return offInWindows ? Status.OFF_IN_WINDOWS : Status.ON;
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (enabled) {
            registry.setRunValue(valueName, command);
            registry.deleteApprovedValue(valueName); // turned off in Windows before: on again
            LOG.info("Sonorune now starts when you sign in to Windows");
        } else {
            registry.deleteRunValue(valueName);
            registry.deleteApprovedValue(valueName); // nothing left behind
            LOG.info("Sonorune no longer starts when you sign in to Windows");
        }
    }

    /** Windows' record: the first byte is odd (3 or 7) when the user turned the entry off. */
    private boolean turnedOff(byte[] record) {
        return record.length > 0 && (record[0] & 1) == 1;
    }
}
