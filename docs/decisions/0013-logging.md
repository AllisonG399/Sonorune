# 0013 – Log files

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

Until M8, Sonorune logged only to the console. That is fine while developing with `./gradlew :app:run`, but an installed app has no console, and the window's error messages already said "the log has details". Without a log file, nobody could find those details, and a problem reported by a user couldn't be diagnosed.

The log must stay private: Sonorune has no telemetry and never sends anything anywhere (CLAUDE.md). It must never contain the webhook token or, later, the GitHub token (ADR 0005, ADR 0007). It does contain song titles and artists, because "Saved a play of …" lines are the main way to check what Sonorune received.

## Decision

- **Where:** a `logs` folder in Sonorune's data folder (`AppDataPaths.logDirectory()`), for example `%LOCALAPPDATA%\Sonorune\logs\sonorune.log` on Windows. `Launcher` passes the folder to Logback in the system property `sonorune.logDirectory` before anything logs, because Logback reads its configuration on first use.
- **How much:** Logback's `SizeAndTimeBasedRollingPolicy`: at most 1 MB per file, files older than 14 days are deleted, and all files together stay under 5 MB. Old files are cleaned up at startup too.
- **What:** the same lines as the console (Sonorune at `INFO`, other libraries at `WARN`, Flyway at `INFO`), with the date. UTF-8. One startup line records the Java and operating system versions, which helps with reports. No tokens, ever: the token-redaction rules of ADR 0005 apply to the file as to the console.
- **Console:** still on, for development.
- **Tests:** `app/src/test/resources/logback-test.xml` logs to the console only, so tests never write log files.
- **Finding it:** the Settings section has a "Log files" entry with an **Open log folder** link, which creates the folder if needed and opens it in the system's file manager. Error messages in the window point there ("Settings → Open log folder has the details") instead of to "the log".
- **Privacy:** the log stays on this computer and is never uploaded. Users share it only if they choose to, for example in a bug report; the security policy asks them to check it first.

## Consequences

- Problems can be diagnosed after the fact, on any installation.
- The log holds song titles and the data folder path (which contains the user name). That is acceptable for a local file, but it is a reason never to upload logs automatically.
- Disk use is bounded at about 5 MB.
- New code must keep tokens out of log messages and exception messages, as before.
