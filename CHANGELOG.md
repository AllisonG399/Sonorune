# Changelog

All notable changes to Sonorune are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- Gradle multi-module build (`core`, `infrastructure`, `app`) with Kotlin DSL, a version catalog, and a shared `buildSrc` convention plugin.
- JavaFX 21 application entry point and main window.
- Code quality tooling: Spotless (google-java-format, AOSP style), SpotBugs, and JaCoCo coverage reports.
- GitHub Actions CI workflow and weekly Dependabot updates.
- Architecture overview and ADRs 0001–0004 (module boundaries, Java and JavaFX versions, SQLite with JDBC and Flyway, MIT license).
- Community files: contributing guide, security policy, code of conduct, changelog, and issue and pull request templates.
- ADR 0005 and a Web Scrobbler integration guide, based on a localhost proof of concept: delivery to `127.0.0.1` works, and the webhook is authenticated with a secret URL token plus an Origin check.
- Sanitised real Web Scrobbler payloads as test fixtures.
- Domain foundations in `core`: `NameKey` for case-, whitespace-, and Unicode-insensitive name matching; typed IDs for artists, albums, tracks, and listening events; the `Artist`, `Album`, `Track`, and `ListeningEvent` entities; `PlayReport` (an incoming play) and `RecentPlay` (one row of the recently played list); and `InvalidMetadataException` for rejected song metadata.
- Repository ports in `core` for artists, albums, tracks, and listening events, with `RepositoryException` for storage failures.
- ADR 0006: domain model, identity rules, and database schema.
- ADR 0007 (proposed): GitHub music card in the first release, rendered and published by Sonorune.
- ADR 0008: the webhook receiver saves a scrobble before replying, so a play is never lost silently; settings live in `sonorune.properties`; the webhook URL is shown in the main window.
- `WebhookToken`: the 128-bit secret in the webhook URL, generated with `SecureRandom`, compared in constant time, and never shown by `toString()`.
- `SettingsStore`: creates `sonorune.properties` on first start, keeps the same webhook token across restarts, repairs invalid values instead of failing, writes atomically, and restricts the file to its owner on macOS and Linux.
- `WebhookReceiver`: the loopback-only HTTP server for Web Scrobbler. It checks method (405), token (404), Origin (403), and size (413, 64 KiB, also for chunked bodies), drops requests slower than 10 seconds, and lets a `WebhookSink` decide the reply (200, 400, or 500). Integration tests send real HTTP requests to a server on a free port.
- The app starts the receiver in the background and shows the webhook URL with a **Copy** button at the bottom of the window, or explains why the receiver couldn't start (for example, the port is in use). Logging goes to the console.
- ADR 0011: the desktop UI design. A clean, cozy, slightly retro look in six colors taken from the logo: cream paper panels on a warm gray window, a deep teal now-playing panel, and peach lines between songs. System fonts with a Georgia wordmark, record-sleeve covers, role-based design tokens with contrast rules, relative times, and a collapsible Web Scrobbler setup section.
- ADR 0010: album artwork is downloaded in the background after a play is saved, only from allowlisted HTTPS hosts, checked to be a real JPEG or PNG, and kept in a local cache.
- Artwork types in `core`: `ImageFormat` recognises JPEG and PNG by their magic bytes, `ArtworkImage` holds a verified image, and the `ArtworkProvider` (download) and `ArtworkCache` (store) ports are kept separate.
- `HttpArtworkProvider`: downloads artwork only from the ADR 0010 allowlist, re-checking every redirect. It gives up after 10 seconds or 5 MiB, measured while reading rather than trusting the server, and keeps only real JPEG or PNG images. Tested against a deliberately misbehaving local server.
- `FileArtworkCache`: keeps each cover in the `artwork` folder of the data directory, named by the SHA-256 of its URL. Writes are atomic and serialized, and identical covers aren't rewritten (needed on Windows, where a file can't be replaced while it's in use).
- `ArtworkService`: returns a cover from the cache, or downloads and caches it. As a `PlayListener`, it fetches each new play's cover on its own background thread, so the webhook reply never waits, and it doesn't retry a failed cover for an hour.
- The app fetches the cover of every new play in the background and keeps it in the `artwork` folder of the data directory.
- ADR 0009 and the Web Scrobbler parser: Jackson 3 reads webhook bodies into typed records holding only the fields Sonorune uses. Unknown fields are ignored, and malformed bodies are rejected. Tested with all eight real payloads captured in the spike.
- `WebScrobblerAdapter`: turns parsed payloads into `PlayReport`s. It prefers corrected text, falls back to the request time when a play has no start time, and uses the page's own HTTPS artwork. The Last.fm cover URL Web Scrobbler also sends is ignored, because Sonorune replaces Last.fm. Cached scrobbles give one play per song.
- `ListeningEventProcessor`: records a play by finding or creating its artist, album, and track, filling in a track's album, duration, and artwork the first time they are known, and saving the play unless it's a duplicate. Unit-tested with in-memory fake repositories, without a database.
- `PlaybackTracker`: remembers what is playing now (memory only). The latest event by send time wins, which also resolves the mixed-metadata `nowplaying` after a skip, and the state expires after the song's duration (or 10 minutes) without news (ADR 0007).
- `PlayListener`: the processor tells registered listeners about every new play (Observer pattern), for the Recently Played view and the GitHub card. A failing listener is logged and never affects the saved play.
- `WebScrobblerSink`: the real webhook handler, which replaces the temporary logging sink. Scrobbles are saved before the reply; one unusable play in a cached scrobble doesn't lose the others; a storage failure replies 500. Playback events update the now-playing state. Sonorune now saves your plays.
- `GetRecentPlays` use case: the UI's only way to read the listening history. It returns the five most recent plays, newest first, and reports a storage failure instead of showing an empty list.
- `GetNowPlaying` use case: read-only access to what is playing now, safe to call on the JavaFX thread.
- `BackgroundRunner`: runs slow UI work (database reads, artwork loading) off the JavaFX thread and hands results back on it, in order, logging any failure first. Tested without a running JavaFX toolkit.
- ADR 0012: running in the background is an opt-in setting (off by default) with a system tray icon. With it off, closing the window warns that recording stops. Starting at login comes later.
- `RelativeTimeFormatter`: shows when a song was played as "just now", "3 min ago", "2 h ago", "Yesterday 21:14", "Dec 1", or "Dec 1, 2025", by calendar day in the local time zone.
- `RecentlyPlayedViewModel`: the state of the Recently played list (loading, empty, error, or the five plays) with an "Artist · Album" line per row. It reloads without flickering, loads covers on a separate worker so a slow download never delays the list, keeps the drawn placeholder when a cover is missing, and updates the times without reading the database. Tested without starting JavaFX.
- `NowPlayingViewModel`: the panel at the top of the window shows the song playing now ("Listening now" or "Paused"), or the latest play ("Last played · 3 min ago") when nothing is live, and switches to it once a closed tab's song expires. Each song's cover is loaded once, in the background, and a cover that arrives after the song changed is ignored.
- The new main window (ADR 0011): the logo and the Georgia wordmark over a thin double rule, then a cream paper panel with the teal now-playing panel (large cover) and the five most recent plays (record-sleeve covers, "Artist · Album", relative times, thin peach lines, a peach hover tint), and a second paper panel for the Web Scrobbler setup. Covers are decoded in the background at display size, with a drawn ♫ placeholder. Every text color passes WCAG AA. `theme.css` maps role tokens to the six palette colors; buttons, text fields, and the scrollbar are restyled flat, without gradients or focus glow. The logo is also the window and taskbar icon.
- Live updates: a new play appears in Recently played as soon as it's saved, without a restart, and the now-playing panel follows. `RefreshOnNewPlay` (a `PlayListener`) hands the reload to the JavaFX thread and lets plays that arrive together share one reload. `AppServices.addPlayListener` registers UI listeners before startup.
- The Settings section (with the Web Scrobbler URL) is collapsible and sits right below the list. It opens by itself on first start and when the receiver can't start, and never closes by itself. Keyboard focus outlines appear only when navigating with the keyboard.
- Running in the background (ADR 0012): a "Keep recording when the window is closed" setting in the new Settings section, off by default. With it on, closing the window hides it and Sonorune keeps recording in the system tray (Open Sonorune / Quit), with a one-time notification. With it off, closing shows a notice that recording stops, offering to keep recording in the background or quit, with "Don't remind me again". The settings are stored in `sonorune.properties`.
- The new Sonorune logo (a teal disc with an orange record in peach vines) is shown larger in the header (64 px, with a 32 px wordmark) and is the window, taskbar, and tray icon.
- ADR 0007 updated: the GitHub card keeps its layout but uses the app's six colors and the Sonorune logo instead of the initials.
- ADR 0013 and a log file: Sonorune now writes `logs/sonorune.log` in its data folder, rotated (1 MB per file, 14 days, 5 MB in total), never containing the webhook token. Settings has an "Open log folder" link, and error messages point to it.
- Crash safety net: any error no code caught, on any thread, is logged instead of lost. An error in the window also shows a banner saying that Sonorune is still recording and where the details are, until dismissed.
- ADR 0014: only one Sonorune runs at a time. A second launch brings the running one to the front, even from the tray, and exits, instead of failing with "port already in use". The lock is released by the operating system even after a crash.
- ADR 0015: no scrobble is lost when the database can't be written. The play is kept in `pending-plays.jsonl` in the data folder (forced to disk before Web Scrobbler gets its reply) and saved into the history at its original time once the database works again: at startup and every 5 minutes. Web Scrobbler now gets 200 for such a play; 500 only if it can't even be kept.
- ADR 0016: the listening history is checked with SQLite's integrity check at every start and copied to `backups/` (newest 3 kept) before any schema upgrade. If it is damaged or can't be opened, Sonorune still receives plays and keeps them safe, never writes to the damaged file, explains the problem in the window, and recovers by itself once the history can be used again.
- Logging off or shutting down Windows with Sonorune open is safe and never blocked by the close notice (checked by simulating the session-end messages). Sonorune now closes its receiver properly in that case too, and the receiver stops gracefully on every quit, so a scrobble arriving at that moment is still saved and answered.
- Every received webhook is logged (`Received a '<event>' webhook`), and so are duplicate plays, so it's always clear whether Web Scrobbler sent something.
- SQLite persistence in `infrastructure`: the sqlite-jdbc driver and Flyway, the `V1` schema migration (ADR 0006), a connection factory that enforces foreign keys on every connection, and the per-OS data folder (`AppDataPaths`).
- JDBC repositories for artists, albums, tracks, and listening events, with integration tests on temporary databases. Duplicate plays are ignored atomically, and the five most recent plays are read in one query that uses the `listening_event_recent` index.
