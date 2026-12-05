# Development

## Prerequisites

- JDK 21 (Temurin recommended). Gradle is **not** required; use the included wrapper.

## Common commands

| Command | What it does |
|---|---|
| `./gradlew build` | Compile, check formatting, run SpotBugs, run tests, write coverage reports |
| `./gradlew :app:run` | Launch the app |
| `./gradlew spotlessApply` | Reformat code (google-java-format, AOSP style, 4-space indent) |
| `./gradlew test` | Run tests only |

On Windows, use `gradlew.bat` from PowerShell or `./gradlew` from Git Bash.

## Local data

When Sonorune runs, it stores its data in a per-user folder (`AppDataPaths`):

| OS | Folder |
|---|---|
| Windows | `%LOCALAPPDATA%\Sonorune` |
| macOS | `~/Library/Application Support/Sonorune` |
| Linux | `$XDG_DATA_HOME/sonorune`, or `~/.local/share/sonorune` |

The database is `sonorune.db` in that folder, album covers are cached in `artwork/` (one file per artwork URL, named by its SHA-256; safe to delete, [ADR 0010](../decisions/0010-artwork-download-and-cache.md)), plays that couldn't be saved yet wait in `pending-plays.jsonl` until they are retried ([ADR 0015](../decisions/0015-pending-plays.md); the file exists only while plays are waiting), and settings (such as the webhook token, the background setting, and the GitHub card's repository; never the GitHub token, which is in the system's secure storage, ADR 0017) are in `sonorune.properties` ([ADR 0008](../decisions/0008-webhook-receiver-behaviour.md)). Every database connection enables foreign keys and sets `busy_timeout = 5000`, so a second writer waits up to 5 seconds instead of failing with "database is locked". On start, `DatabaseSetup` runs SQLite's `quick_check`, copies the history to `backups/` before any schema upgrade (newest 3 kept), and then Flyway applies the migrations in `infrastructure/src/main/resources/db/migration` ([ADR 0016](../decisions/0016-database-health.md)). If the history is damaged or can't be opened, Sonorune still receives plays (they wait in `pending-plays.jsonl`) and the window explains the problem; a damaged history is never written to. Never edit a migration that has been applied; add a new `V2__...sql` instead. Flyway rejects changed checksums and misnamed files.

## Running the app

`./gradlew :app:run` opens the window and, in the background, loads the settings, migrates the database, and starts the webhook receiver. Logs go to the console and to `logs/sonorune.log` in the data folder, rotated and capped at about 5 MB (`app/src/main/resources/logback.xml`, [ADR 0013](../decisions/0013-logging.md)); in the app, Settings → Open log folder opens it. Tests log to the console only (`app/src/test/resources/logback-test.xml`). The webhook URL with its token is shown only in the window, never in the log. Only one Sonorune runs per data folder ([ADR 0014](../decisions/0014-single-instance.md)): if one is already running, `./gradlew :app:run` just brings it to the front and exits. To run a development copy next to your everyday Sonorune, give it its own data folder and port, for example in PowerShell:

```powershell
$env:LOCALAPPDATA = "$env:TEMP\sonorune-dev"     # a separate data folder (Windows)
New-Item -ItemType Directory -Force "$env:LOCALAPPDATA\Sonorune" | Out-Null
Set-Content "$env:LOCALAPPDATA\Sonorune\sonorune.properties" "webhook.port=47399"
./gradlew :app:run
```

On macOS and Linux, set `XDG_DATA_HOME` (Linux) or run under another user account instead. Note that the GitHub card's token lives in the system's secure storage, which belongs to your user account, not to the data folder: a development copy sees your real token, so keep the card turned off in development copies unless you mean to publish. If port 47321 is taken by another program, the window says so; change `webhook.port` in `sonorune.properties`.

To check what Sonorune receives, read the console or the log file:

- `Received a '<event>' webhook`: one line per event from Web Scrobbler (`nowplaying`, `paused`, `resumedplaying`, `scrobble`).
- `Saved a play of "<title>" by <artist>`, or `Ignored a duplicate of the play …`, for each scrobbled play.
- `WARN` lines explain rejected requests (wrong token, web-page Origin, too large, malformed) and skipped plays (unusable metadata).

If a song you played past its halfway point produced no `Received a 'scrobble' webhook` line, Web Scrobbler didn't send it. Check the song's status in the Web Scrobbler popup.

## Version

The version is set once, in `gradle.properties` (`0.1.0-SNAPSHOT` while developing; the plain number for a release). The build writes it into `sonorune-version.properties` in the app's resources, and `AppVersion` reads it for the log's first line and the "About" line at the bottom of Settings ([ADR 0018](../decisions/0018-packaging-and-release.md)).

## Packaging

The installer is built on Windows with the JDK's `jlink` and `jpackage` and the WiX Toolset 3.14 ([ADR 0018](../decisions/0018-packaging-and-release.md)).

- `./gradlew :app:windowsIcon` makes `app/build/packaging/sonorune.ico` from `images/logo.png`. Replace the PNG to change the icon.
- `./gradlew :app:jpackageImage` builds `app/build/jpackage/image/Sonorune/`: `Sonorune.exe` with Sonorune's own Java runtime, trimmed by `jlink` to the modules in `runtimeModules` (`app/build.gradle.kts`). Run it straight from there to test the packaged app; use a separate data folder (see above) to keep your real history out of it.
- `./gradlew :app:jpackageMsi` builds `app/build/jpackage/installer/Sonorune-<version>.msi` (needs the WiX Toolset 3.14). It installs for all users to `C:\Program Files\Sonorune`. The installer version drops `-SNAPSHOT`.
- **When a library changes**, check the runtime modules: run `jdeps --ignore-missing-deps --print-module-deps --multi-release 21 *.jar` in `app/build/jpackage/input` and add anything new to `runtimeModules`. Modules loaded only indirectly (TLS, `jdk.zipfs`, logback's optional ones) are listed there with a reason. A missing one shows as `NoClassDefFoundError` or a TLS failure in the packaged app's log.
- `./gradlew :app:thirdPartyNotices` writes `THIRD-PARTY-NOTICES.md` in the repository root and in `app/build/packaging/`, from the bundled libraries' POMs (version, license, project page, parent POMs included) and the license and notice files inside their jars. Jars without any get their upstream text from `app/src/packaging/notices/<group>.txt` (see the README there); the task fails if a library has neither. `jpackageImage` runs it and ships the file as `app\THIRD-PARTY-NOTICES.txt`, which the "Third-party notices" link in Settings opens (the link is hidden when running from source). **When a library is added or updated,** commit the regenerated file, and refresh any hand-kept text for that library.
- These tasks run only on Windows and aren't part of `./gradlew build` (`thirdPartyNotices` runs anywhere).

## Tests

- **Unit tests** (`core`) need nothing external.
- **View models** (`app`) are tested as plain Java: JavaFX properties work without starting JavaFX or opening a window.
- **Integration tests** (`infrastructure`, and `AppServices` in `app`) use free ports for HTTP and run against real SQLite files in a JUnit `@TempDir`, which is created fresh for each test and deleted afterwards. They never touch your real Sonorune data. `TestDatabase.migratedIn(dir)` gives a repository test a migrated, empty database.
- **Failure paths are tested, not just the happy path:** a damaged or locked database, files that can't be written, a failed backup blocking an upgrade, plays that can't be saved, malformed or incomplete webhooks. Tests break things on purpose with temporary files and folders (for example, a folder where a file should be).
- **Not unit-tested, on purpose:** JavaFX views and controllers, the AWT tray icon, and the startup wiring in `SonoruneApplication` and `Launcher`. Their logic lives in the view models and services, which are tested; they themselves need a real window. That is why `app` shows about 43% line coverage while `core` and `infrastructure` are above 90%. Also untested: situations this platform can't produce (SHA-256 missing, atomic moves unsupported, POSIX permissions on Windows), thread-interrupt handlers, and slow timeouts that would slow every build.
- **Checks against the real system, only on request:** `-PkeyringCheck` (Credential Manager, ADR 0017) and `-PstartupCheck` (the Windows `Run` registry key, ADR 0018) each use a throwaway entry and remove it again. Never test start at login by checking the box in a copy run from `app/build/jpackage/image`: that writes your real `Sonorune` startup value, pointing at the build folder.
- **Checking a start at sign-in:** run `Sonorune.exe --login` from `app/build/jpackage/image/Sonorune/` with a separate data folder. With `background.enabled=true` in that folder's `sonorune.properties`, no window opens and the tray icon appears; otherwise the window opens.
- **Checking the window for real:** run a separate copy with its own data folder and port (see "Running the app" above), so your real history is never touched. Send it a real captured payload from `infrastructure/src/test/resources/webscrobbler/`, for example in PowerShell: `Invoke-WebRequest -Method Post -Uri <webhook URL from the window> -ContentType application/json -InFile infrastructure/src/test/resources/webscrobbler/scrobble.json`.

## Reports

After a build, each module writes reports to `<module>/build/reports/`:

- `tests/test/index.html`: test results
- `jacoco/test/html/index.html`: coverage (informational, with no minimum)
- `spotbugs/main.html`: static analysis findings (any finding fails the build)

## Continuous integration

`.github/workflows/ci.yml` runs on every push and on pull requests to `develop` and `main`. It sets up JDK 21, runs `spotlessCheck`, then `build`, and uploads reports as an artifact. Dependabot opens weekly grouped updates for Gradle dependencies and GitHub Actions against `develop`.

`.github/workflows/release.yml` builds the Windows installer when a `v*` tag is pushed and attaches it, with its SHA-256, to a **draft** GitHub Release ([ADR 0018](../decisions/0018-packaging-and-release.md)). Its checks are PowerShell scripts in `.github/scripts/`, which also run locally:

- `release-version.ps1 [-Tag v0.1.0]`: the installer version; with a tag, fails unless it matches `gradle.properties` exactly.
- `check-notices.ps1`: after `:app:thirdPartyNotices`, fails if the committed `THIRD-PARTY-NOTICES.md` is out of date.
- `release-notes.ps1 -Version 0.1.0 -Sha256 <hash> -Out notes.md`: the release notes from the CHANGELOG section `## [0.1.0]`.

For the branching workflow and pull request rules, see [CONTRIBUTING.md](../../CONTRIBUTING.md).

## SpotBugs suppressions

Add them to `config/spotbugs/exclude.xml`, each with a comment explaining why. Prefer fixing the code.

## VS Code

After changing a `build.gradle.kts` or `gradle/libs.versions.toml`, or after adding a new `src/test/java` folder, run **Java: Reload Projects** (`Ctrl+Shift+P`). Until then, the editor can show errors such as "import cannot be resolved", or "not on the classpath", that `./gradlew build` doesn't have. If reloading doesn't help, run **Java: Clean Java Language Server Workspace**. When the editor and Gradle disagree, Gradle is right, because it's what CI runs.

## Tool version notes

- google-java-format is pinned to **1.28.0** (the version bundled with Spotless 8.9). Newer releases (1.37.0) fail inside Spotless on JDK 21 with an `InvocationTargetException`. Test before bumping it.
