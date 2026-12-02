# CLAUDE.md

Guidance for Claude Code when working in this repository.

## Project

**Sonorune** is a local-first, open-source desktop app (Java + JavaFX) that records music listening history. Web Scrobbler (browser extension) detects playback on YouTube Music and POSTs webhook events to a local HTTP receiver in Sonorune. Sonorune stores completed plays in SQLite and shows the **five most recently played songs** with artwork, title, artist, and album.

> Naming: early planning docs call the project "SoundLog". The project name is **Sonorune**. Use `Sonorune` in code, docs, and UI, and use `com.sonorune` as the base package.

**MVP north star:** A reliable, private, locally stored record of the five most recently played songs, with album artwork, song titles, and artist information. Don't add features that compromise this.

## Current Status

- Phase 1 (Project Foundation) is in progress. Done so far: Gradle multi-module build, package layout, the JavaFX entry point and window, Spotless, SpotBugs, JaCoCo, the GitHub Actions CI workflow, Dependabot, the [architecture overview](docs/architecture/overview.md), and ADRs 0001–0004. Community files (CONTRIBUTING, SECURITY, CODE_OF_CONDUCT, CHANGELOG, issue/PR templates) are on `docs/community-files`; M1 is complete once that merges into `develop`.
- Work through phases and milestones in order. Finish and validate each milestone before starting unrelated features.

## Tech Stack

| Concern | Choice |
|---|---|
| Language | Java 21 LTS (toolchain) |
| UI | JavaFX 21 LTS + FXML + JavaFX CSS (`org.openjfx.javafxplugin`, `app` only) |
| Build | Gradle 9 wrapper, **Kotlin DSL** (`*.gradle.kts`), multi-module, versions in `gradle/libs.versions.toml`, shared config in the `buildSrc` convention plugin `sonorune.java-conventions` |
| DB | SQLite via plain JDBC (no ORM, no HikariCP) |
| Migrations | Flyway (`infrastructure/src/main/resources/db/migration`) |
| HTTP out | `java.net.http.HttpClient` |
| HTTP in | JDK lightweight HTTP server (`com.sun.net.httpserver`) |
| JSON | Jackson |
| Logging | SLF4J + Logback |
| Tests | JUnit Jupiter (JUnit 6 platform), Mockito (attached as a javaagent), AssertJ, JaCoCo |
| Quality | Spotless with google-java-format **AOSP style (4-space indent)**, pinned to 1.28.0 (newer versions fail in Spotless). SpotBugs on main code only; any finding fails the build. Suppressions go in `config/spotbugs/exclude.xml` with a reason |
| CI | GitHub Actions (`.github/workflows/ci.yml`: spotlessCheck + build on JDK 21), Dependabot weekly (targets `develop`) |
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
│   │     artwork.provider, artwork.cache, filesystem}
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
Web Scrobbler → `POST http://127.0.0.1:<port>/webhook/webscrobbler` → receiver (validate, respond fast) → parser → adapter (normalize to the internal event) → `ListeningEventProcessor` → find or create Track/Artist/Album → save `ListeningEvent` → artwork resolution (async) → notify observers → ViewModel reloads the 5 most recent → JavaFX UI.

## Domain Rules

- **Track and ListeningEvent are separate.** Playing one song five times gives 1 Track row and 5 ListeningEvent rows.
- Models: `Track`, `Artist`, `Album`, `ListeningEvent`. They are immutable where practical (records are fine), and a ListeningEvent's identifying fields can't change after it's created.
- Only `scrobble` events are persisted to history. `nowplaying`, `paused`, and `resumedplaying` update in-memory playback state only. `loved` is out of scope for now.
- Deduplicate retried or duplicate webhooks (for example with `existsBySourceEventId` or a natural key on track identity plus timestamp). Order history by the event timestamp, not by arrival time, because events can arrive out of order.
- Missing metadata (album, artist, artwork, an invalid URL) must never crash the app or produce misleading data. Store absent values as absent; don't invent them.

## Web Scrobbler Integration

- Reference: https://github.com/web-scrobbler/web-scrobbler/wiki/Webhook-API
- Likely payload fields (**verify them against captured real events before relying on them**): `eventName`, `time`, `data.song.processed.{track,artist,album}`, `parsed.{trackArt,duration,currentTime,isPlaying}`, `metadata.{trackArtUrl,trackUrl}`, `connectorLabel`.
- Acknowledge the request promptly with a 2xx response, then hand off processing. **Never download artwork before responding.**
- The authentication mechanism, and whether Web Scrobbler can deliver to localhost, are still unconfirmed. Prove both with a minimal proof of concept (Phase 3 / M4) before building on them.

## Security (non-negotiable)

- Bind the receiver to `127.0.0.1` only, never `0.0.0.0`. Enforce a request size limit and timeouts, handle malformed JSON safely, and authenticate requests once the mechanism is confirmed.
- Use prepared statements only. Never build SQL by string concatenation. Enable SQLite foreign keys (`PRAGMA foreign_keys = ON`).
- Use HTTPS for outbound calls. Set timeouts and a maximum download size. Check that downloaded artwork really is an image, and don't trust arbitrary remote URLs.
- Store credentials (future GitHub token) in OS secure storage only. Never put them in plaintext config or `java.util.prefs`, and never write them to logs or exception messages.
- Privacy: no telemetry, no accounts, no central server. Never publish anything without the user explicitly configuring it.
- Never commit secrets, local `.db` files, cached artwork, or build output.

## Threading

Network, DB, and image work must never run on the JavaFX Application Thread. Use `javafx.concurrent.Task` or executors, and update the UI only through `Platform.runLater` or JavaFX property bindings on the FX thread.

## Code Standards

- OOP and SOLID: focused single-responsibility classes, small interfaces (for example, artwork retrieval and caching are separate interfaces), composition over inheritance, constructor injection, and minimal static or global state.
- Use patterns where they solve a real problem: Repository, Adapter (Web Scrobbler), Strategy (artwork providers), Observer (UI refresh on a new event), MVVM. Don't add patterns just for show.
- Never swallow exceptions silently. Log actionable context through SLF4J.
- Document public APIs and important interfaces with Javadoc.
- Formatting is enforced by Spotless. Run it before committing.

## Testing

- Write tests alongside features, not afterward. Cover failure paths, not just the happy path.
- Unit tests cover domain models, normalization, event processing, dedup, timestamp ordering, recent-five selection, and artwork selection.
- Integration tests cover JDBC repos with migrations, webhook parsing, and artwork caching. **Always use an isolated temp DB or directory, never the user's real data.**
- Treat coverage as an indicator, not a target.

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
- Record architectural decisions as ADRs in `docs/decisions/`.
- Keep docs in sync with the implementation.

## Phases / Milestones

1. **Foundation (M1):** Gradle multi-module, Java/JavaFX, Spotless, .gitignore, CI, base docs. The JavaFX app builds and launches.
2. **Domain + DB (M2–M3):** models, ports, schema, Flyway, JDBC repos, integration tests.
3. **Web Scrobbler (M4–M5):** localhost proof of concept, auth, parsing, normalization, nowplaying vs. scrobble, dedup, persistence.
4. **Artwork (M6):** extract the URL, validate, download, filesystem cache, placeholder fallback.
5. **UI (M7):** design system, layout, Recently Played (5), loading, empty, and error states, auto-refresh.
6. **Reliability (M8):** error handling, dedup, tests.
7. **Optional (M9, post-MVP):** GitHub music-card SVG, secure credentials, more providers.
8. **Release (M10):** jpackage installers, docs, GitHub Releases.

**Outside the MVP:** GitHub card, analytics, social features, extra providers, Last.fm import, cloud sync, accounts, hosted backend.

## Open Decisions

Confirm these with the user and record each one as an ADR. Don't assume an answer.
- Final DB schema
- Webhook auth mechanism and localhost delivery compatibility
- Background/system-tray operation in the first release?
- GitHub music card in the first release?
- JPMS / `module-info.java` for jpackage (revisit in Phase 8)

Settled (see `docs/decisions/`): the three-module layout and Kotlin DSL (0001), Java 21 + JavaFX 21 LTS (0002), SQLite + JDBC + Flyway (0003), and the MIT license (0004).

## Third-Party Rights

Album artwork, fonts, and external APIs have their own terms. Don't bundle or redistribute third-party artwork in the repo, and respect each provider's terms.
