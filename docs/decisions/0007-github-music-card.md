# 0007 – GitHub music card

- **Status:** Proposed (decisions agreed; implemented and accepted in M9)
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

- Sonorune renders the card itself, in Java, in a new `infrastructure.github` package. The existing **layout** is ported exactly: the 900×620 size, fonts, coordinates, and "currently listening" and "recently played" sections. There is no Node.js dependency and no Last.fm API key.
- **The card's colors match the app** (decided 2026-12-04): the six colors of ADR 0011 (record gray `#97867f`, cream `#f6f2e7`, teal `#273a3e`, brown `#56453b`, peach `#e0c0b1`, orange `#b06419`) replace the card's current palette, mapped role by role as in the app (for example, main text teal and secondary text brown on cream, cream text on teal), with the same contrast rules. The exact mapping onto the card's elements is agreed with the maintainer, with a rendered preview, when the card is built in M9.
- Data comes from `ListeningEventRepository.findMostRecent` (`RecentPlay`, [ADR 0006](0006-domain-model-and-schema.md)) and from the in-memory now-playing state (M5).
- The top section shows the now-playing track if there is a current one, otherwise the most recent play. The list shows the five most recent plays, excluding the now-playing track, as the current script does.
- Artwork is read from Sonorune's artwork cache (M6) and embedded as a base64 data URI. It must be embedded, because GitHub's image proxy doesn't load external images inside an SVG. Without artwork, the existing "♫" placeholder is shown.
- **Every piece of text is XML-escaped** before it goes into the SVG (`&`, `<`, `>`, `"`, `'`). Song titles and artist names come from the web, so this prevents broken or injected markup. Escaping and truncation are unit-tested.
- Each row links to a **YouTube Music search** for its title and artist (`https://music.youtube.com/search?q=<url-encoded "title artist">`). It doesn't use the stored video ID, because the spike showed that ID can belong to a different song during track changes.
- **The Sonorune logo replaces the "AG" initials** (decided 2026-12-04): the card shows the logo mark (`images/logo.png`, ADR 0011) where the initials were, embedded as a base64 data URI like the artwork. There is no watermark text setting.

**"Listening now"**

- Web Scrobbler sends `paused`, but nothing when a tab or browser is closed. The now-playing state therefore **expires**: once the track's duration (or 10 minutes, if unknown) has passed since its last event, with no new event, it counts as finished. The card then shows the most recent play with "✦ Recently played".

**Publishing**

- Sonorune updates the file in the user's profile repository through the GitHub REST API (`PUT /repos/{owner}/{repo}/contents/{path}`), using `java.net.http.HttpClient` over HTTPS with timeouts.
- **Rate limit:** at most **one push every 10 minutes**, and only when the rendered SVG differs from the last one pushed. When now-playing expires, one more push is scheduled, so the card doesn't keep saying "Listening now".
- The commit message stays "🎵 Update currently listening".
- **Configuration**, all required before anything is published: repository owner and name, file path (default `assets/currently-listening.svg`), branch (default `main`), and a GitHub token.
- **Token:** a fine-grained personal access token limited to the one repository, with only "Contents: read and write". It is stored only in the operating system's secure storage (Windows Credential Manager, macOS Keychain, Secret Service on Linux), never in a file, `java.util.prefs`, logs, or exception messages. The library for secure storage is chosen in M9, with a reason, as CLAUDE.md requires for new dependencies.
- **Off by default.** Nothing is published until the user configures and enables the card. Publishing failures (offline, expired token, rate limit) are logged and retried at the next allowed time. They never affect recording plays.
- All rendering and network work runs off the JavaFX Application Thread.

**Cutover**

- Once Sonorune's card works, the maintainer disables the Last.fm workflow in the profile repository, so the two don't overwrite each other's file.

## Consequences

- The card's design was first kept exactly as it is (2026-12-03). On 2026-12-04 the maintainer decided to keep its **layout** but use **the app's colors** and **the Sonorune logo instead of the initials** (see Rendering). User-selectable style options remain a later feature, after the first release.
- The card only updates while Sonorune is running, the same limit as recording plays. The opt-in `runInBackground` setting (ADR 0012) keeps it running with the window closed.
- The profile repository gets up to about six commits an hour while listening, and none while idle.
- The card publicly shows what the user listens to. That's the purpose of the feature, so it is strictly opt-in.
- The SVG design now lives in Sonorune's code. Changing the look means changing Java code and its tests, not the profile repository's script.
- Sonorune gets its first outbound integration that writes data. Its security rules (HTTPS only, scoped token, secure storage, no secrets in logs) are reviewed in the M9 pull request.
