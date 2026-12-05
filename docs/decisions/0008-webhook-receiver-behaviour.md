# 0008 – Webhook receiver behaviour, settings, and showing the webhook URL

- **Status:** Accepted
- **Date:** 2026-12-03
- **Supersedes:** the "Responses and processing" part of [ADR 0005](0005-webscrobbler-webhook-delivery-and-auth.md). The rest of ADR 0005 still applies.

## Context

ADR 0005 says the receiver "replies 200 immediately and hands the event to a background executor", and also that "a `scrobble` that passed validation must not be lost". These conflict: if Sonorune replied 200 and then crashed, or failed to save, before the background save, the play would be lost. Web Scrobbler never retries, and it would think the delivery succeeded.

M3 showed that saving a play to the local SQLite file takes a few milliseconds, so saving before replying doesn't make the reply noticeably slower.

M4 also needs two things that weren't decided yet: where Sonorune keeps its own settings (starting with the webhook token), and how the user sees the webhook URL before the real UI exists (M7).

## Decision

**When to reply**

- **`scrobble`:** the receiver parses the payload and saves the play to SQLite, then replies. If the save succeeds or the play is a duplicate, it replies **200**. If saving fails (`RepositoryException`), it replies **500**, so Web Scrobbler shows an error instead of silently losing the play. *Changed in M8 by [ADR 0015](0015-pending-plays.md): a play the history can't take is kept as a pending play and saved later, and the reply is 200; 500 remains only for a play that can't even be kept.*
- **A scrobble with unusable metadata** (`InvalidMetadataException`, such as a blank title) is logged and replied to with **200**. Retrying can't fix it, and an error in the browser would only confuse the user.
- **`nowplaying`, `paused`, `resumedplaying`:** these update the in-memory playback state and reply **200** immediately.
- **`loved` and unknown events:** **200**, ignored.
- **Malformed JSON:** **400**. The ADR 0005 checks still come first: method **405**, token **404**, Origin **403**, size **413**.
- Slow work never happens before the reply. Artwork download (M6) and the GitHub card (M9) run afterwards, in the background.

**Settings**

- Sonorune's settings are in `sonorune.properties` in the data folder (`AppDataPaths`). It's a plain `key=value` file read and written with `java.util.Properties`, so no dependency is needed.
- It holds the webhook token (`webhook.token`) and the port (`webhook.port`, default 47321). Later it also holds the GitHub card options and the watermark text.
- It's written atomically: write to a temporary file, then move it over the old one. A crash during writing therefore can't leave a half-written settings file.
- **The GitHub token is never stored here**, only in OS secure storage ([ADR 0007](0007-github-music-card.md)). The webhook token is allowed here: ADR 0005 explains why.

**Showing the webhook URL**

- Until the M7 UI exists, the main window shows the webhook URL in a read-only text field with a **Copy** button. M7 restyles this section.
- The token is shown only there. It is never written to logs (ADR 0005).

**Port in use**

- If the port is taken (for example, by another copy of Sonorune), the receiver doesn't start. The window says so, and Sonorune keeps running, so the existing history can still be viewed. The error is logged without the token.

## Consequences

- No validated scrobble can be lost silently. Either it is saved, or Web Scrobbler shows an error.
- The handler thread waits for the SQLite write. Writes are short, and `busy_timeout` (5 s) covers rare lock contention with the UI's reads.
- The parser and processor (M5) must be fast and must never download anything. That was already required.
- A small amount of UI (the URL field) is built in M4, before the M7 design work.
- CLAUDE.md's "reply 200 as soon as the request is validated" rule changes to match this ADR.
