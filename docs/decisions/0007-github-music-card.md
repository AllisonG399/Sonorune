# 0007 – GitHub music card

- **Status:** Accepted (implemented in M9; live on the maintainer's profile since 2026-12-04)
- **Date:** 2026-12-03

## Context

The maintainer's GitHub profile already shows a music card: an SVG with the current or latest track (with album art) and the five most recently played tracks. Today it is produced outside Sonorune:

- A Node.js script (`scripts/generate-lastfm-card.js` in the profile repository) calls the **Last.fm API** for the last six plays. It downloads the artwork, embeds it as a base64 data URI, renders the SVG, and writes `assets/currently-listening.svg`.
- A GitHub Actions workflow runs it **every 30 minutes, 6:00–22:30 America/Chicago**, and commits the file only when it changed (`stefanzweifel/git-auto-commit-action`).
- Each "recently played" row links to the track's Last.fm page. The card shows "● Listening now" when Last.fm reports a track as now playing, and an "AG" watermark.

Sonorune replaces Last.fm as the source of listening history, and it is local-first ([ADR 0005](0005-webscrobbler-webhook-delivery-and-auth.md)): the history lives only in a SQLite file on the user's computer. A scheduled job on GitHub can't reach it, so the card must be **pushed from the user's computer** instead of pulled from a server.

On 2026-12-03 it was decided to include the card in the **first release**, not after the MVP.

## Decision

**Rendering**

- Sonorune renders the card itself, in Java, in a new `infrastructure.github` package. There is no Node.js dependency and no Last.fm API key.
- **The card is redesigned to look like Sonorune** (decided 2026-12-04, M9): the same content as before (the current or latest song with its cover, and the five most recently played), but in the app's design language and six colors (ADR 0011): cream paper on the record-gray frame, a teal panel for the current song, peach lines between songs, sentence-case headings, and the Sonorune logo. It stays 900×620 or close to it, so it fits the profile as before. The list rows show small thumbnail covers (shrunk before embedding, so the file stays small) and **no times**: the card is only republished when something changes, so a relative time like "2 min ago" would go stale on the profile (both decided 2026-12-04). The design was agreed with the maintainer on 2026-12-04 from a preview rendered with real history (see `docs/integrations/github-card.md`). The original layout is recorded in `docs/integrations/github-card.md` for reference.
- Data comes from `ListeningEventRepository.findMostRecent` (`RecentPlay`, [ADR 0006](0006-domain-model-and-schema.md)) and from the in-memory now-playing state (M5).
- The top section shows the now-playing track if there is a current one, otherwise the most recent play. The list shows the five most recent plays, excluding the now-playing track, as the current script does.
- Artwork is read from Sonorune's artwork cache (M6) and embedded as a base64 data URI. It must be embedded, because GitHub's image proxy doesn't load external images inside an SVG. Without artwork, the existing "♫" placeholder is shown.
- **Every piece of text is XML-escaped** before it goes into the SVG (`&`, `<`, `>`, `"`, `'`). Song titles and artist names come from the web, so this prevents broken or injected markup. Escaping and truncation are unit-tested.
- Each row links to a **YouTube Music search** for its title and artist (`https://music.youtube.com/search?q=<url-encoded "title artist">`). It doesn't use the stored video ID, because the spike showed that ID can belong to a different song during track changes.
- **The Sonorune logo replaces the "AG" initials** (decided 2026-12-04): the card shows the logo mark (`images/logo.png`, ADR 0011), embedded as a base64 data URI like the artwork. There is no watermark text setting.

**"Listening now"**

- Web Scrobbler sends `paused`, but nothing when a tab or browser is closed. The now-playing state therefore **expires**: once the track's duration (or 10 minutes, if unknown) has passed since its last event, with no new event, it counts as finished. The card then shows the most recent play with "✦ Recently played".

**Publishing**

- Sonorune updates the file in the user's profile repository through the GitHub REST API (`PUT /repos/{owner}/{repo}/contents/{path}`), using `java.net.http.HttpClient` over HTTPS with timeouts (`GitHubContentsPublisher`, M9). It first reads the file's current version (`GET` on the same path, `?ref=<branch>`) and **skips the upload when GitHub already has exactly this card**, so there are no empty commits, even after a restart. If the file changed in between (409/422), it reads it again and retries once.
- **Redirects are never followed**, so the token can't be sent to another host; the token travels only in the `Authorization: Bearer` header. Requests identify themselves only as `User-Agent: Sonorune`.
- **Every failure has a reason** (`CardPublishException`): a rejected token (401), no access to the repository (403), a missing repository, branch, or path (404, or a redirect), rate limiting (403 with `x-ratelimit-remaining: 0`, or 429; retried after GitHub's reset or `retry-after` time), a conflict, or GitHub being unreachable (5xx, timeouts, offline). The first three need the user; the others are retried later. Messages are in plain words and never contain the token.
- **Where to publish** (`CardDestination`): owner, repository, path, and branch are checked against GitHub's naming rules, and paths can't contain `..`, empty parts, or a leading slash, so nothing can steer the request elsewhere.
- **Rate limit:** at most **one push every 10 minutes**, and only when the card differs from the last one pushed. When now-playing expires, one more push is scheduled, so the card doesn't keep saying "Listening now".
- **How the schedule works** (`CardPublishingService`, M9): a background thread calls `tick()` once a minute. It does nothing while the card is off or not set up (no GitHub or keyring access at all). Otherwise it builds the card's content and stops if that is identical to what was last published, so most minutes cost one small history read and no rendering. A changed card is rendered and published once 10 minutes have passed since the last try; every try counts, failed or not. An expired live song changes the content to "Last played", so it is published by the same rule.
- **After a failure:** temporary ones (offline, GitHub errors, conflicts) are retried at the next allowed time; rate limits after GitHub's reset time. A rejected token, missing access, or a wrong name stop the tries until the user changes the settings or the token, so a bad token never hammers GitHub. Every failure is caught and shown as a status in Settings; none can affect recording.
- **"Publish now"** skips the 10-minute wait (but not GitHub's rate limit) and lifts a stop.
- **No quiet hours** (decided 2026-12-04): unlike the old workflow (6:00–22:30 only), the card is published whenever Sonorune records a change, at any time of day, within the 10-minute limit.
- The commit message stays "🎵 Update currently listening".
- **Configuration**, all required before anything is published: repository owner and name, file path (default `assets/currently-listening.svg`), branch (default `main`), and a GitHub token. In the app (M9) it is the "GitHub card" part of the Settings section: an on/off checkbox (off by default), the repository fields with "Save repository" (checked before saving), a password field with "Save token" and "Remove token" (afterwards the window only says whether a token is saved), a link to GitHub's page for creating a fine-grained token, the status in plain words ("Published at 15:20.", "… Next try at 15:30.", "Stopped: …"), "Publish now", and "Open preview" (draws the current card into a temporary file and opens it in the browser, without publishing). Everything except the token is saved in `sonorune.properties` (`card.enabled`, `card.owner`, `card.repository`, `card.path`, `card.branch`).
- **Token:** a fine-grained personal access token limited to the one repository, with only "Contents: read and write". It is stored only in the operating system's secure storage (Windows Credential Manager, macOS Keychain, Secret Service on Linux), never in a file, `java.util.prefs`, logs, or exception messages. The library is **`java-keyring`** (decided 2026-12-04): BSD 3-Clause (MIT-compatible; its notice ships with the installers), one API for Windows Credential Manager, the macOS Keychain, and the Linux Secret Service. It was preferred to JNA's `jna-platform` alone (fewer dependencies, but Windows only) so that macOS and Linux work too; Microsoft's `credential-secure-storage-for-java` was ruled out because it was archived in March 2025. Its own README notes that, for apps installed with MSI or EXE installers, Credential Manager offers no protection from other programs running as the same user; the token's narrow scope and expiry limit that risk. Details in [ADR 0017](0017-token-storage.md).
- **Off by default.** Nothing is published until the user configures and enables the card. Publishing failures (offline, expired token, rate limit) are logged and retried at the next allowed time. They never affect recording plays.
- All rendering and network work runs off the JavaFX Application Thread.

**Cutover**

- Once Sonorune's card works, the maintainer disables the Last.fm workflow in the profile repository, so the two don't overwrite each other's file.
- *Done on 2026-12-04:* with a fine-grained token limited to the profile repository (Contents: read and write), Sonorune published the card ("🎵 Update currently listening") and it shows on the maintainer's profile. The file path stayed `assets/currently-listening.svg`, so the profile README needed no change.

## Consequences

- The card's design was first kept exactly as it is (2026-12-03), then kept in layout with the app's colors and logo, and finally (2026-12-04) redesigned to look like Sonorune (see Rendering). User-selectable style options remain a later feature, after the first release.
- The card only updates while Sonorune is running, the same limit as recording plays. The opt-in `runInBackground` setting (ADR 0012) keeps it running with the window closed.
- The profile repository gets up to about six commits an hour while listening, and none while idle.
- The card publicly shows what the user listens to. That's the purpose of the feature, so it is strictly opt-in.
- The SVG design now lives in Sonorune's code. Changing the look means changing Java code and its tests, not the profile repository's script.
- Sonorune gets its first outbound integration that writes data. Its security rules (HTTPS only, scoped token, secure storage, no secrets in logs) are reviewed in the M9 pull request.
