# 0012 – Running in the background

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

Web Scrobbler sends each play once and never retries (ADR 0005, ADR 0008). Plays made while Sonorune isn't running are lost for good. Today, closing the window quits the app.

Running in the background, with the window closed and an icon in the system tray, would avoid most of those losses. But some people expect closing a window to quit the program, and an app that silently keeps running can feel intrusive. JavaFX has no system tray API. Java's built-in `java.awt.SystemTray` (part of the JDK) has one, but some Linux desktops have no tray at all.

## Decision

**A setting, off by default**

- `sonorune.properties` gets a `runInBackground` setting, default `false`. `SettingsStore` reads, repairs, and writes it like the other settings.
- The setting is a checkbox in the window, "Keep recording when the window is closed", and it takes effect immediately, without a restart.

**When the setting is off** (the default)

- Closing the window quits Sonorune, as before.
- Before quitting, Sonorune shows a short notice: closing stops recording, and plays made while Sonorune is closed can't be recovered. The notice offers:
  - **Quit**
  - **Keep running in the background**, which turns the setting on
  - **Don't remind me again**
- The notice doesn't appear when the system shuts down or the user logs out.

**When the setting is on**

- Closing the window hides it, and Sonorune keeps recording. A tray icon has the menu **Open Sonorune** and **Quit**.
- The first time the window is hidden, a one-time tray notification says that Sonorune is still recording and can be quit from the tray icon.
- The tray uses `java.awt.SystemTray`, so no new dependency is added. Clicks on the tray menu (AWT thread) are passed to the JavaFX Application Thread with `Platform.runLater`.
- Where no system tray is available, the checkbox is disabled with the explanation "Not available on this desktop", and closing quits.

**Later (not in this decision)**

- Starting Sonorune automatically at login. This differs on each OS (Windows startup folder, macOS login item, Linux autostart file) and fits with the installers in M10.

## Consequences

- People who never touch the setting get the familiar behaviour, plus a clear warning about what closing costs.
- The tray work is its own step after the M7 window: the setting, the close notice, the tray icon, and the one-time notification.
- `app` uses `java.desktop` (AWT) for the tray. When JPMS arrives in Phase 8, `module-info.java` must require it.
- The GitHub card (ADR 0007) only updates while Sonorune runs, so it also benefits from the setting.
