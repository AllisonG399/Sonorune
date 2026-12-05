package com.sonorune.infrastructure.startup;

import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;
import java.util.Optional;

/** The real {@link StartupRegistry}, through JNA's Windows registry functions. */
final class JnaStartupRegistry implements StartupRegistry {

    static final String RUN = "Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    static final String APPROVED =
            "Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\StartupApproved\\Run";

    private static final WinReg.HKEY USER = WinReg.HKEY_CURRENT_USER;

    @Override
    public Optional<String> runValue(String name) {
        try {
            if (!exists(RUN, name)) {
                return Optional.empty();
            }
            return Optional.of(Advapi32Util.registryGetStringValue(USER, RUN, name));
        } catch (RuntimeException e) {
            throw new StartAtLoginException("Couldn't read Windows' list of startup programs", e);
        }
    }

    @Override
    public void setRunValue(String name, String command) {
        try {
            Advapi32Util.registryCreateKey(USER, RUN); // there already, but harmless
            Advapi32Util.registrySetStringValue(USER, RUN, name, command);
        } catch (RuntimeException e) {
            throw new StartAtLoginException("Windows didn't let Sonorune add itself to startup", e);
        }
    }

    @Override
    public void deleteRunValue(String name) {
        try {
            if (exists(RUN, name)) {
                Advapi32Util.registryDeleteValue(USER, RUN, name);
            }
        } catch (RuntimeException e) {
            throw new StartAtLoginException(
                    "Windows didn't let Sonorune remove itself from startup", e);
        }
    }

    @Override
    public Optional<byte[]> approvedValue(String name) {
        try {
            if (!exists(APPROVED, name)) {
                return Optional.empty();
            }
            return Optional.of(Advapi32Util.registryGetBinaryValue(USER, APPROVED, name));
        } catch (RuntimeException e) {
            throw new StartAtLoginException("Couldn't read Windows' Startup apps settings", e);
        }
    }

    @Override
    public void deleteApprovedValue(String name) {
        try {
            if (exists(APPROVED, name)) {
                Advapi32Util.registryDeleteValue(USER, APPROVED, name);
            }
        } catch (RuntimeException e) {
            throw new StartAtLoginException("Couldn't change Windows' Startup apps settings", e);
        }
    }

    private static boolean exists(String key, String name) {
        return Advapi32Util.registryKeyExists(USER, key)
                && Advapi32Util.registryValueExists(USER, key, name);
    }
}
