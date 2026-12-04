# 0014 – Only one Sonorune at a time

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

Nothing stopped Sonorune from starting twice. The second copy couldn't open the webhook port, showed "port already in use", and looked broken, while the first copy kept recording unseen, perhaps hidden in the system tray (ADR 0012). This happened during M7 testing. Two copies would also both write to the same SQLite database and settings file.

## Decision

- **A lock file.** At startup, before the window or the receiver, `Launcher` locks `sonorune.lock` in the data folder with an operating-system file lock (`FileChannel.tryLock`) and holds it until Sonorune quits. The operating system releases the lock when the process ends, even after a crash or a forced kill, so a stale lock can never block a start.
- **A second launch hands over and exits.** If the lock is taken, the new launch writes `show-window.request` into the data folder and exits at once, without opening a window or touching the port.
- **The running Sonorune comes to the front.** It watches the data folder (`WatchService`, on a daemon thread). When the request appears, it deletes it and shows its window: restoring it if minimized, showing it again if it was hidden in the tray, and bringing it to the front. Only the copy that deletes the file acts on it, so one request shows the window once.
- **Why a file, not a network signal:** no extra port, nothing listening, and no authentication needed; only the same user can write to their data folder.
- **If the lock can't be checked** (for example, the data folder isn't writable), Sonorune logs a warning and starts anyway: running without the guard is better than not running.
- `SingleInstance` lives in `infrastructure.filesystem` and is tested with temporary folders.
- The "port already in use" message now says another program has the port, since it can no longer be a second Sonorune.

## Consequences

- Double-clicking Sonorune while it runs just shows it, which also answers "where did it go?" when it is hidden in the tray.
- Windows may refuse to move a window to the front for another process; then the window is shown and its taskbar button flashes instead.
- While developing, `./gradlew :app:run` only brings an already running (installed) Sonorune to the front. To run a development copy next to it, give the copy its own data folder (see the development guide).
- The lock is per data folder, so per user. Different users on one computer each run their own Sonorune, but they would still compete for the default webhook port.
