# 0005 – Web Scrobbler webhook delivery and authentication

- **Status:** Accepted; the "Responses and processing" part is superseded by [ADR 0008](0008-webhook-receiver-behaviour.md)
- **Date:** 2026-12-03

## Context

Sonorune receives plays from the Web Scrobbler browser extension through its webhook feature. The [Webhook API wiki](https://github.com/web-scrobbler/web-scrobbler/wiki/Webhook-API) documents the payload shape but not the HTTP details, authentication, localhost support, or retry behaviour. CLAUDE.md required a proof of concept before building on any of these.

The spike (`spike/webscrobbler-localhost`, 2026-12-03) ran a throwaway capture server on `127.0.0.1` against Web Scrobbler **3.24.0** in **Chrome 158** on Windows 11, with the YouTube Music connector. Findings:

- **Localhost delivery works.** `http://127.0.0.1:<port>` and `http://localhost:<port>` both receive events. No HTTPS and no browser permission prompt were needed.
- Requests are `POST` with `Content-Type: application/json` (no charset; the body is UTF-8). Bodies were 1.3 to 3.5 KB. There is no CORS preflight.
- Every request carries `Origin: chrome-extension://<extension-id>`.
- **No authentication is offered.** Setup asks only for a URL and an application name, and the name is not sent. The URL's path and query string are passed through unchanged.
- **No retries and no queue.** A play that scrobbles while the receiver is down, or that gets an HTTP 500, is never resent. A 15-second response delay caused no duplicate.
- Several webhooks can be configured, and each receives every event in parallel.
- Event details (the duplicate `nowplaying` on track change, timestamps, missing metadata) are recorded in [the integration guide](../integrations/web-scrobbler.md).

## Decision

**Transport**

- The receiver uses the JDK HTTP server bound to `127.0.0.1` only (never `0.0.0.0`), on a configurable port with default **47321**.
- Only `POST` to the webhook path is accepted. Other methods get 405.
- The request body limit is **64 KiB** (about 20 times the largest payload seen). Larger bodies get 413 without being parsed.
- Bodies are always decoded as UTF-8, whatever `Content-Type` says.

**Authentication: secret token in the path, plus an Origin check**

- On first run, Sonorune generates a random 128-bit token (32 lowercase hex characters, `SecureRandom`). The webhook URL is `http://127.0.0.1:47321/webhook/webscrobbler/<token>`, and the settings UI shows it for the user to copy into Web Scrobbler.
- The token is compared in constant time (`MessageDigest.isEqual`). A missing or wrong token gets **404** with no detail, so the endpoint doesn't reveal that it exists.
- If an `Origin` header is present, it must use an extension scheme (`chrome-extension://` or `moz-extension://`). Requests with any other Origin (for example `https://` from a web page) are rejected with 403. Extension IDs are **not** pinned, because they differ between browsers and stores, and Firefox's ID is random per install.
- The token is stored in Sonorune's local configuration file in the user's app data directory, not in OS secure storage. It only guards a loopback endpoint, and Web Scrobbler itself stores it in plain text in the browser's extension settings. The token is never logged; logs show the path as `/webhook/webscrobbler/***`.
- The user can regenerate the token, which invalidates the old URL.

**Responses and processing**

- After authentication, size and JSON checks, the receiver replies **200** immediately and hands the event to a background executor. Malformed JSON gets 400. Unknown or unsupported events (such as `loved`) get 200 and are ignored, because Web Scrobbler treats any non-200 as an error.
- Web Scrobbler never retries, so a `scrobble` that passed validation must not be lost to downstream work. It is persisted first, and slow work (artwork download) happens afterwards, asynchronously.

**Event semantics**

- Only `scrobble` is persisted. Each entry of `data.songs` is one play. If `songs` is absent, `data.song` is used.
- `nowplaying`, `paused` and `resumedplaying` only update in-memory playback state. The event with the latest `time` wins, because the first `nowplaying` after a track change carries mixed metadata from two songs.
- A play's timestamp is `metadata.startTimestamp` (epoch seconds, when the play started). History is ordered by it, never by `time` or arrival order.
- Deduplication uses the natural key **(startTimestamp, artist, track)**. A genuine repeat of the same song has a different start time, while a duplicate delivery (for example the same URL configured twice) has the same key.
- Field mapping and fallbacks are defined in [the integration guide](../integrations/web-scrobbler.md#field-mapping).

## Consequences

- Setup for users is: copy one URL into Web Scrobbler. Nothing needs installing or granting in the browser.
- Web pages can't inject plays (Origin check), and local processes can't without reading the token from Sonorune's config.
- **Plays that happen while Sonorune isn't running are lost.** Web Scrobbler doesn't queue them. This makes the open decision about background or system-tray operation more important; it will be decided in its own ADR.
- The `infrastructure.webscrobbler` packages hold all Web Scrobbler field names. `core` sees only normalized events.
- Sanitised captured payloads are kept as test fixtures in `infrastructure/src/test/resources/webscrobbler/`. They are the reference input for the parser and adapter tests in M5.
- **Not yet verified:** Firefox and other Chromium browsers, and connectors other than YouTube Music. The Origin rule already allows `moz-extension://`. Check this before claiming Firefox support.
