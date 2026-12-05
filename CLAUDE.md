# CLAUDE.md

Guidance for Claude Code when working in this repository.

## Project

**Sonorune** is a local-first, open-source desktop app (Java + JavaFX) that records music listening history. Web Scrobbler (browser extension) detects playback on YouTube Music and POSTs webhook events to a local HTTP receiver in Sonorune. Sonorune stores completed plays in SQLite and shows the **five most recently played songs** with artwork, title, artist, and album.

> Naming: early planning docs call the project "SoundLog". The project name is **Sonorune**. Use `Sonorune` in code, docs, and UI, and use `com.sonorune` as the base package.

**Sonorune replaces Last.fm.** It never contacts Last.fm: no account, no API calls, no Last.fm artwork (Web Scrobbler's `metadata.trackArtUrl` is ignored).

**MVP north star:** A reliable, private, locally stored record of the five most recently played songs, with album artwork, song titles, and artist information. Don't add features that compromise this.

## Current Status

- Phase 1 (Project Foundation, M1) is complete: Gradle multi-module build, package layout, the JavaFX entry point and window, Spotless, SpotBugs, JaCoCo, CI, Dependabot, the [architecture overview](docs/architecture/overview.md), ADRs 0001–0004, and the community files.
- The Web Scrobbler localhost spike and M2–M6 are merged: the backend receives, deduplicates, and saves plays, and caches their covers.
- M7 (the desktop window) is complete on `feat/recently-played-ui` and verified in real use (2026-12-04): the now-playing panel and the five most recent plays with covers ([ADR 0011](docs/decisions/0011-desktop-ui-design.md)), live updates, the collapsible Settings section, and running in the background with a tray icon ([ADR 0012](docs/decisions/0012-background-operation.md)). Merged.
- M8 (reliability) is complete on `feat/reliability` (2026-12-04): a rotating log file and crash safety net (ADR 0013), only one Sonorune at a time (ADR 0014), pending plays so no scrobble is lost (ADR 0015), database integrity checks, backups before upgrades, and receiving even when the history can't be used (ADR 0016), a safe logoff/shutdown (ADR 0012), and failure-path tests. Merged.
- M9 (the GitHub card) is complete on `feat/github-card` and live on the maintainer's profile (2026-12-04): `BuildMusicCard`, the SVG renderer in Sonorune's design, `GitHubContentsPublisher`, `CardPublishingService` (at most every 10 minutes, only on change), the token in the system's secure storage via `java-keyring` (ADR 0017), and the "GitHub card" part of Settings ([ADR 0007](docs/decisions/0007-github-music-card.md), [card design](docs/integrations/github-card.md)). Merged.
- M10 (release) is complete on `feat/packaging` (2026-12-04), following [ADR 0018](docs/decisions/0018-packaging-and-release.md): the version in the app, the Windows icon, `jlink`/`jpackage` tasks building an MSI (installed and checked by the maintainer), generated third-party notices, start at sign-in, the tag-triggered release workflow (draft releases), and the install docs ([README](README.md#install-windows), [RELEASING.md](RELEASING.md)). **Sonorune 0.1.0 was released on 2026-12-04** (GitHub Release, Windows MSI). `develop` is now `0.1.1-SNAPSHOT`.
- Work through phases and milestones in order. Finish and validate each milestone before starting unrelated features.

## Tech Stack

| Concern | Choice |
|---|---|
| Language | Java 21 LTS (toolchain) |
| UI | JavaFX 21 LTS + FXML + JavaFX CSS (`org.openjfx.javafxplugin`, `app` only) |
| Build | Gradle 9 wrapper, **Kotlin DSL** (`*.gradle.kts`), multi-module, versions in `gradle/libs.versions.toml`, shared config in the `buildSrc` convention plugin `sonorune.java-conventions` |
| DB | SQLite via plain JDBC (no ORM, no HikariCP) |
| Migrations | Flyway (`infrastructure/src/main/resources/db/migration`); `DatabaseSetup` checks integrity first and backs up to `backups/` before any upgrade ([ADR 0016](docs/decisions/0016-database-health.md)) |
| HTTP out | `java.net.http.HttpClient` |
| HTTP in | JDK lightweight HTTP server (`com.sun.net.httpserver`) |
| Secure storage | `java-keyring` (Windows Credential Manager, macOS Keychain, Linux Secret Service) for the GitHub card token only, behind `CardTokenStore`, `infrastructure` only ([ADR 0017](docs/decisions/0017-token-storage.md)) |
| Start at login | `jna-platform` (already bundled with `java-keyring`) writes the user's `Run` registry value, `infrastructure.startup` only, installed app on Windows only ([ADR 0018](docs/decisions/0018-packaging-and-release.md)) |
| JSON | Jackson **3** (`tools.jackson.*`, unchecked exceptions), `infrastructure` only; typed DTO records, unknown fields ignored ([ADR 0009](docs/decisions/0009-json-parsing-with-jackson-3.md)) |
| Logging | SLF4J + Logback: a rotating file in `logs/` in the data folder (1 MB per file, 14 days, 5 MB total) plus the console ([ADR 0013](docs/decisions/0013-logging.md)) |
| Tests | JUnit Jupiter (JUnit 6 platform), Mockito (attached as a javaagent), AssertJ, JaCoCo |
| Quality | Spotless with google-java-format **AOSP style (4-space indent)**, pinned to 1.28.0 (newer versions fail in Spotless). SpotBugs on main code only; any finding fails the build. Suppressions go in `config/spotbugs/exclude.xml` with a reason |
| CI | GitHub Actions (`.github/workflows/ci.yml`: spotlessCheck + build on JDK 21; `.github/workflows/release.yml`: on a `v*` tag, the MSI and its SHA-256 on a draft release, ADR 0018), Dependabot weekly (targets `develop`) |
| Packaging | jpackage |

**Do not introduce** Spring/Spring Boot, a DI framework, an ORM, or a connection pool. Use plain constructor injection, wired by hand in the app module. Add a new third-party dependency only when it solves a real problem, and say why.

## Architecture

Layered architecture, with MVVM in the presentation layer. Module dependencies: `core ← infrastructure ← app` (and `core ← app`). These are enforced by Gradle, so a forbidden import fails to compile. See [ADR 0001](docs/decisions/0001-module-boundaries.md).

```
sonorune/
├── core/            depends on nothing (slf4j-api only)
│   └── com.sonorune.core.{domain.model, domain.exception, application.usecase, application.service, ports}
├── infrastructure/  depends on core
│   ├── com.sonorune.infrastructure.{database.configuration, database.repository,
│   │     webscrobbler.receiver, webscrobbler.parser, webscrobbler.adapter,
│   │     artwork.provider, artwork.cache, filesystem, github, startup}
│   └── src/main/resources/db/migration/   Flyway SQL
├── app/             depends on core + infrastructure + JavaFX; composition root
│   ├── com.sonorune.app            Launcher (plain main), SonoruneApplication (JavaFX lifecycle)
│   ├── com.sonorune.app.config     wiring (constructor injection by hand)
│   ├── com.sonorune.app.navigation
│   ├── com.sonorune.app.ui.common  shared UI/FX-thread helpers
│   ├── com.sonorune.app.ui.<feature>   Controller + ViewModel per feature (e.g. ui.recentlyplayed)
│   └── src/main/resources/{fxml, styles, images, fonts}
├── buildSrc/        sonorune.java-conventions plugin
├── gradle/          libs.versions.toml, wrapper
└── docs/            architecture/, development/, integrations/, decisions/ (ADRs)
```

- **UI code is grouped by feature**, not by type. A new screen gets its own `ui.<feature>` package.
- Every package has a `package-info.java` stating its responsibility. Keep them accurate.
- No JPMS (`module-info.java`) until packaging (Phase 8). That's why `Launcher` must not extend `Application`.
- Don't create packages for out-of-scope phases ahead of time (for example `infrastructure.github`).
- Don't add modules beyond these three without a new ADR.

### Layer rules (enforce these)
- **core** has no dependencies on JavaFX, JDBC/SQLite, Jackson, or HTTP libraries. It defines ports such as `ListeningEventRepository`, `TrackRepository`, `AlbumRepository`, `ArtworkProvider`, and `ArtworkCache`.
- **infrastructure** implements the core ports. Everything specific to an external provider (Web Scrobbler field names, artwork URLs) stays in its adapter.
- **app**: controllers stay thin. Controllers bind to ViewModels, and ViewModels call application use cases. Controllers and ViewModels never touch JDBC or repositories directly.
- The application layer depends on abstractions, for example `ListeningEventRepository`, never `SqliteListeningEventRepository`.

### Event flow
Web Scrobbler → `POST http://127.0.0.1:<port>/webhook/webscrobbler/<token>` → receiver (validate) → parser → adapter (normalize to the internal event) → `ListeningEventProcessor` → find or create Track/Artist/Album → save `ListeningEvent` → reply 200 (ADR 0008) → artwork resolution (async) → notify observers → ViewModel reloads the 5 most recent → JavaFX UI.

## Domain Rules

- **Track and ListeningEvent are separate.** Playing one song five times gives 1 Track row and 5 ListeningEvent rows.
- Models: `Track`, `Artist`, `Album`, `ListeningEvent`. They are immutable where practical (records are fine), and a ListeningEvent's identifying fields can't change after it's created.
- Only `scrobble` events are persisted to history. `nowplaying`, `paused`, and `resumedplaying` update in-memory playback state only. `loved` is out of scope for now.
- Match names with `NameKey` (NFC, stripped, whitespace collapsed, lowercased with `Locale.ROOT`); display the first-seen text. A track is identified by artist + title, never album; it keeps the first non-empty album, duration, and artwork URL seen (ADR 0006 addendum). Multi-performer credits ("NF & mgk") are one artist, never split. See [ADR 0006](docs/decisions/0006-domain-model-and-schema.md).
- Missing **required** metadata (blank title/artist) throws the unchecked `InvalidMetadataException` and the play is rejected. Invalid **optional** values (non-positive duration, non-`https` artwork URL, blank text) are turned into absent values by `PlayReport`, never rejecting the play. Null IDs are programming errors (`NullPointerException`).
- Deduplicate duplicate deliveries with the natural key **(startTimestamp, artist, track)**. A repeat play of the same song has a different start time. Order history by `metadata.startTimestamp` (when the play started), not by `time` or arrival order.
- Missing metadata (album, artist, artwork, an invalid URL) must never crash the app or produce misleading data. Store absent values as absent; don't invent them.

## Web Scrobbler Integration

- Reference: https://github.com/web-scrobbler/web-scrobbler/wiki/Webhook-API
- Verified behaviour, payload fields, field mapping and quirks: [docs/integrations/web-scrobbler.md](docs/integrations/web-scrobbler.md). Decisions: [ADR 0005](docs/decisions/0005-webscrobbler-webhook-delivery-and-auth.md). Real sanitised payloads: `infrastructure/src/test/resources/webscrobbler/`. Use these, not the wiki, as the source of truth (for example, the wiki's `connectorLabel` doesn't exist; use `connector.id`).
- **Auth:** a random 128-bit token in the URL path (constant-time compare, wrong token → 404), plus rejecting any non-extension `Origin`. Never log the token.
- **Reply timing (ADR 0008):** a `scrobble` is saved to SQLite *before* replying: 200 if saved or a duplicate; if SQLite fails, the play is kept in `pending-plays.jsonl` and saved later, also 200 (ADR 0015); 500 only if it can't even be kept; 200 (logged) for unusable metadata. `nowplaying`/`paused`/`resumedplaying` update memory and get 200 immediately; unknown events get 200; malformed JSON gets 400. **Never download artwork or publish the card before responding.**
- Settings live in `sonorune.properties` in the data folder (`java.util.Properties`, written atomically). The webhook URL is shown in the main window with a Copy button, never in logs.
- **Web Scrobbler never retries.** A validated `scrobble` must be persisted, never dropped by downstream failures. `PlayRecorder` keeps a play the history can't take in the pending store and retries at startup and every 5 minutes (ADR 0015). Plays made while Sonorune isn't running are lost; the "Keep recording when the window is closed" setting (`background.enabled`, ADR 0012, off by default) keeps it recording in the system tray. With it off, closing first shows a notice that recording stops.
- The first `nowplaying` after a track change mixes two songs' metadata. Only the latest playback event (by `time`) counts, and it's never persisted: `PlaybackTracker` keeps it in memory and expires it after the song's duration (or 10 minutes) without news.
- `PlayListener`s (Observer) are told about each new play on the webhook thread, before the reply: they must return quickly and hand real work to another thread.
- Always decode bodies as UTF-8; there's no charset in `Content-Type`.

## Security (non-negotiable)

- Bind the receiver to `127.0.0.1` only, never `0.0.0.0`. Enforce a request size limit and timeouts, handle malformed JSON safely, and authenticate requests as described in ADR 0005 (64 KiB body limit).
- Use prepared statements only. Never build SQL by string concatenation. Enable SQLite foreign keys (`PRAGMA foreign_keys = ON`).
- Use HTTPS for outbound calls. Set timeouts and a maximum download size. Check that downloaded artwork really is an image, and don't trust arbitrary remote URLs. For artwork ([ADR 0010](docs/decisions/0010-artwork-download-and-cache.md)): only allowlisted hosts (`*.googleusercontent.com`, `*.ytimg.com`; never Last.fm); 5 s connect and 10 s total timeouts; at most 5 MiB; JPEG or PNG only, checked by magic bytes; downloaded on a background thread after the play is saved; every cover kept in `artwork/` (SHA-256 file names).
- Store credentials (the GitHub card token) in OS secure storage only, through `CardTokenStore` (ADR 0017). Never put them in plaintext config or `java.util.prefs`, and never write them to logs, exception messages, or URLs. `CardToken.toString()` is redacted; only the publisher's `Authorization` header uses `value()`. Outbound GitHub calls: HTTPS to `api.github.com` only, timeouts, capped replies, no redirects followed.
- Privacy: no telemetry, no accounts, no central server. Never publish anything without the user explicitly configuring it.
- Never commit secrets, local `.db` files, cached artwork, or build output.

## UI design (ADR 0011)

- **Unique, clean, and cozy** (warm, plants, reading with music, slightly retro), as clean as YouTube Music or Last.fm. It must not look AI-generated or generic. The GitHub card is redesigned in the same language and colors, with the logo (ADR 0007, M9).
- **Six colors only**, from the logo: `#97867f` record gray (window), `#f6f2e7` cream (paper panels, text on teal), `#273a3e` teal (now-playing panel, main text, Copy), `#56453b` brown (secondary text), `#e0c0b1` peach (row lines, hover, text on teal), `#b06419` orange (live dot and focus only). No dark brown, no green.
- Content sits on cream "paper" panels inside the gray window, because no palette color is readable as small text on the gray (max 3.4:1). Only the large wordmark sits on the gray.
- `app.css` uses only **role** tokens (`window-bg`, `paper-bg`, `text`, `panel-bg`, `row-line`, ...); `theme.css` maps roles to the six colors. Never put a hex value in `app.css`.
- Platform sans-serif (Segoe UI/Arial) everywhere; Georgia bold only for the "Sonorune" wordmark. Bold sentence-case headings. One column; rows separated by thin 1 px lines at a fixed whole-pixel height; 48 px covers in rows, about 140 px for now playing. Record-sleeve covers (4 px radius, hairline edge) and a thin double rule under the header.
- **Never:** neon, glows or drop shadows; glass, blur or gradients; bento or card grids; pill shapes (radius ≤ 8 px); emoji or icon libraries; marketing copy; decorative animation.
- Copy is plain and specific. Empty, loading, and error states are designed, never blank.

## Threading

Network, DB, and image work must never run on the JavaFX Application Thread. Use `javafx.concurrent.Task` or executors, and update the UI only through `Platform.runLater` or JavaFX property bindings on the FX thread.

## Code Standards

- OOP and SOLID: focused single-responsibility classes, small interfaces (for example, artwork retrieval and caching are separate interfaces), composition over inheritance, constructor injection, and minimal static or global state.
- Use patterns where they solve a real problem: Repository, Adapter (Web Scrobbler), Strategy (artwork providers), Observer (UI refresh on a new event), MVVM. Don't add patterns just for show.
- Never swallow exceptions silently. Log actionable context through SLF4J. As a last resort, `UncaughtErrorHandler` logs anything no code caught on any thread and shows a banner for errors on the JavaFX thread (ADR 0013); it is a safety net, not a substitute for handling expected failures.
- Document public APIs and important interfaces with Javadoc.
- Formatting is enforced by Spotless. Run it before committing.

## Testing

- Write tests alongside features, not afterward. Cover failure paths, not just the happy path.
- Unit tests cover domain models, normalization, event processing, dedup, timestamp ordering, recent-five selection, and artwork selection.
- Integration tests cover JDBC repos with migrations, webhook parsing, and artwork caching. **Always use an isolated temp DB or directory, never the user's real data.**
- Treat coverage as an indicator, not a target. JavaFX views, controllers, the tray, and startup wiring are not unit-tested on purpose (their logic is in tested view models and services); check them in a real window run with its own data folder and port (development guide), never against the user's real data.

## Commands

Always use the wrapper. On Windows, `gradlew.bat` works from PowerShell and `./gradlew` from Git Bash.
- `./gradlew build`: compile all modules, run spotlessCheck, SpotBugs, and all tests, and write JaCoCo reports (this is what CI runs)
- `./gradlew test`: run tests (`./gradlew :core:test` runs a single module)
- `./gradlew :app:run`: launch the app
- `./gradlew spotlessApply`: reformat code. **Run it before committing**, or CI fails on formatting.

## Git & Workflow

- `develop` is the integration branch; `main` is release-only. Never commit to, merge into, or open PRs against `main`.
- Branch from `develop` with focused feature branches (for example `feat/...`, `chore/...`, `fix/...`, `docs/...`) and open PRs against `develop`. The maintainer merges; don't merge PRs yourself.
- Write meaningful commit messages, one logical change per commit.
- **Commit in dependency order: every commit must build and pass `./gradlew build` on its own.** A commit may use classes added in an earlier commit, never ones added in a later one. When suggesting commits, number them in the order they must be made. (In PR #7, the app wiring was committed before the class it used, so that commit didn't compile and CI's push run failed while the PR run passed.)
- Record architectural decisions as ADRs in `docs/decisions/`.
- Keep docs in sync with the implementation.

## Phases / Milestones

1. **Foundation (M1):** Gradle multi-module, Java/JavaFX, Spotless, .gitignore, CI, base docs. The JavaFX app builds and launches.
2. **Domain + DB (M2–M3):** models, ports, schema, Flyway, JDBC repos, integration tests.
3. **Web Scrobbler (M4–M5):** localhost proof of concept, auth, parsing, normalization, nowplaying vs. scrobble, dedup, persistence.
4. **Artwork (M6):** extract the URL, validate, download, filesystem cache, placeholder fallback.
5. **UI (M7):** design system, layout, Recently Played (5), loading, empty, and error states, auto-refresh. Then the background setting and tray icon (ADR 0012).
6. **Reliability (M8):** error handling, dedup, tests.
7. **GitHub card (M9, in the first release):** GitHub music-card SVG of the last 5 plays, secure credentials. More providers stay post-MVP.
8. **Release (M10):** jpackage installers, docs, GitHub Releases.

**Outside the MVP:** GitHub card style options, analytics, social features, extra providers, Last.fm import, cloud sync, accounts, hosted backend.

## Open Decisions

Confirm these with the user and record each one as an ADR. Don't assume an answer.
- None right now. Later options recorded in ADRs: code signing (ADR 0018), macOS and Linux packages (ADR 0018), GitHub card style options (ADR 0007).

Settled (see `docs/decisions/`): the three-module layout and Kotlin DSL (0001), Java 21 + JavaFX 21 LTS (0002), SQLite + JDBC + Flyway (0003), the MIT license (0004), Web Scrobbler webhook delivery and auth (0005), the domain model, identity rules and database schema (0006), webhook receiver behaviour and settings (0008), JSON parsing with Jackson 3 (0009), artwork download and caching (0010), the desktop UI design (0011), running in the background as an opt-in setting with a tray icon, start at login later (0012), log files plus the crash safety net (0013), only one Sonorune at a time, a second launch showing the running one (0014), pending plays so no scrobble is lost (0015), database health: integrity check, backup before upgrades, receiving even when the history can't be used (0016), the GitHub card token stored with java-keyring (0017), the GitHub music card: redesigned in Sonorune's look, published at most every 10 minutes and only on change, no quiet hours, off by default (0007), and packaging: a Windows MSI (version 0.1.0) installed for all users to `C:\Program Files\Sonorune` (never near the data folder; a per-user install failed WiX's ICE64 check), no JPMS, a jlink-trimmed runtime, start at login as an opt-in setting, generated third-party notices, no code signing yet, releases built by a tag-triggered workflow as drafts (0018).

## Third-Party Rights

Album artwork, fonts, and external APIs have their own terms. Don't bundle or redistribute third-party artwork in the repo, and respect each provider's terms.
