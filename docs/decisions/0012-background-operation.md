# 0012 – Running in the background

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

Web Scrobbler sends each play once and never retries (ADR 0005, ADR 0008). Plays made while Sonorune isn't running are lost for good. Today, closing the window quits the app.

Running in the background, with the window closed and an icon in the system tray, would avoid most of those losses. But some people expect closing a window to quit the program, and an app that silently keeps running can feel intrusive. JavaFX has no system tray API. Java's built-in `java.awt.SystemTray` (part of the JDK) has one, but some Linux desktops have no tray at all.

## Decision

**A setting, off by default**

- `sonorune.properties` gets three keys, read, repaired, and written by `SettingsStore` like the other settings (an invalid value falls back to its default):
  - `background.enabled`: keep running in the tray when the window closes; default `false`
  - `background.remindOnClose`: show the close notice; default `true`
  - `background.trayHintShown`: the one-time tray notification was shown; default `false`
- The setting is a checkbox, "Keep recording when the window is closed", in the window's collapsible **Settings** section (which also holds the Web Scrobbler URL). It takes effect immediately, without a restart, and is saved in the background.

**When the setting is off** (the default)

- Closing the window quits Sonorune, as before.
- Before quitting, Sonorune shows a short notice, "Closing Sonorune stops recording": songs played while Sonorune is closed can't be added later. It offers:
  - **Keep recording in the background** (the default button), which turns the setting on and hides the window
  - **Quit**
  - a **Don't remind me again** checkbox, which applies to either button
- Closing the notice itself, or pressing Escape, cancels: the window stays open.
- Without a system tray, the notice offers only **Quit**.
- The notice doesn't appear when the system shuts down or the user logs out, so it can never block either. *Verified in M8* by sending Windows' session-end messages (`WM_QUERYENDSESSION`, `WM_ENDSESSION` with `ENDSESSION_LOGOFF`) to every window of a test copy, with the setting off (window open) and on (window hidden in the tray): every window allowed the session to end, the notice never appeared, and the program exited by itself within seconds.
- **Ending with the session.** A logoff or shutdown ends Sonorune without JavaFX's `stop()`. A JVM shutdown hook therefore closes the webhook receiver anyway, and the log says "Sonorune is being closed by the system". The receiver stops gracefully on every quit: new requests are refused, and a request in progress gets up to 2 seconds to finish, so a scrobble arriving at that moment is still saved and answered. Whatever is cut off, the data stays consistent, because every write is atomic: SQLite transactions, the forced pending-plays line (ADR 0015), and the atomic writes of settings and covers.

**When the setting is on**

- Closing the window hides it, and Sonorune keeps recording. A tray icon (the logo, tooltip "Sonorune: recording") has the menu **Open Sonorune** and **Quit**; double-clicking it opens the window. The icon is shown only while the setting is on.
- The first time the window is hidden, a one-time tray notification says that Sonorune is still recording and can be quit from the tray icon.
- The tray uses `java.awt.SystemTray`, so no new dependency is added. Clicks on the tray menu (AWT thread) are passed to the JavaFX Application Thread with `Platform.runLater`. Before quitting, the tray icon is removed and Sonorune waits for that, because a leftover icon would keep the AWT thread, and so the program, alive.
- JavaFX's automatic exit when the last window closes is turned off (`Platform.setImplicitExit(false)`); Sonorune decides on every close request and quits explicitly.
- Where no system tray is available, the checkbox is disabled with the explanation "Not available on this desktop", and closing quits.

**Later (not in this decision)**

- Starting Sonorune automatically at login. This differs on each OS (Windows startup folder, macOS login item, Linux autostart file) and fits with the installers in M10. *Decided in M10 (ADR 0018):* a Windows setting, off by default, using the user's `Run` registry key; started at login with this setting on, Sonorune starts in the tray.

## Consequences

- People who never touch the setting get the familiar behaviour, plus a clear warning about what closing costs.
- The tray work is its own step after the M7 window: the setting, the close notice, the tray icon, and the one-time notification.
- `app` uses `java.desktop` (AWT) for the tray. When JPMS arrives in Phase 8, `module-info.java` must require it.
- The GitHub card (ADR 0007) only updates while Sonorune runs, so it also benefits from the setting.
