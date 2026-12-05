# Web Scrobbler integration

Sonorune learns what you play from the [Web Scrobbler](https://github.com/web-scrobbler/web-scrobbler) browser extension, which sends webhook events to Sonorune on your own computer. The decisions behind this integration are recorded in [ADR 0005](../decisions/0005-webscrobbler-webhook-delivery-and-auth.md).

Everything on this page was verified against Web Scrobbler **3.24.0** in **Chrome 158** with the **YouTube Music** connector (December 2026). Other browsers and connectors are untested.

## Setup (for users)

1. Start Sonorune and click **Copy** next to the webhook URL at the bottom of the window. It looks like `http://127.0.0.1:47321/webhook/webscrobbler/<your-token>`.
2. In Web Scrobbler's settings, add a **Webhook**. Paste the URL, and enter `Sonorune` as the application name.
3. Play something on YouTube Music. It is saved once Web Scrobbler scrobbles it, which happens at the halfway point of the song, or after 30 seconds if the duration is unknown.

Things to know:

- Sonorune must be **running** to record plays. Web Scrobbler doesn't resend plays it couldn't deliver.
- Add the Sonorune URL only **once**. Web Scrobbler sends every event to every configured webhook.
- No browser permission prompt appears, and HTTPS isn't needed, because the traffic never leaves your computer.

## Request format

| Property | Observed value |
|---|---|
| Method | `POST` |
| URL | Exactly as configured, including path and query (percent-encoded) |
| `Content-Type` | `application/json` with no charset. The body is UTF-8. |
| `Origin` | `chrome-extension://hhinaapppaileiechjoiifaancjggfjm` (Chrome Web Store build) |
| Other headers | `Sec-Fetch-Mode: cors`, `Sec-Fetch-Site: none`, browser `User-Agent` |
| CORS preflight | None |
| Body size | 1.3–1.7 KB per `nowplaying`/`paused`/`resumedplaying`; about 3–3.5 KB per `scrobble` |
| Expected response | Any 200. Anything else counts as an error. |
| Retries | **None.** Failed or missed deliveries are dropped. |

## Events

| `eventName` | When it is sent | Sonorune's handling |
|---|---|---|
| `nowplaying` | A new track starts (often twice, see below) | In-memory "now playing" state only |
| `paused` | Playback pauses | In-memory state only |
| `resumedplaying` | Playback resumes | In-memory state only |
| `scrobble` | At half the duration, or after 30 s if the duration is unknown | **Persisted** as a listening event |
| `loved` | Love toggled in the extension (not when liking in YouTube Music) | Ignored (out of scope) |

### Payload shape

```jsonc
{
  "eventName": "scrobble",
  "time": 1796318304889,            // epoch ms: when the request was sent
  "data": {
    "song": { /* Song */ },
    "songs": [ { /* Song */ } ],    // scrobble only; each entry is one play
    "currentlyPlaying": true        // scrobble only
  }
}
```

The `Song` object (fields Sonorune uses are in bold):

- `parsed`: values read from the page. **`track`**, **`artist`**, **`album`**, **`albumArtist`**, `duration` (always `null` on YouTube Music), **`uniqueID`** (YouTube video ID), `isPlaying`, **`trackArt`** (YouTube image URL, 544×544), `isPodcast`, `originUrl`, `scrobblingDisallowedReason`, `currentTime`.
- `processed`: values after Web Scrobbler's corrections. **`track`**, **`artist`**, **`album`**, **`albumArtist`**, **`duration`** (seconds, or `null`). Casing can differ from `parsed`.
- `noRegex`, `flags`: internal. `flags.isScrobbled` is `false` even inside a `scrobble`, and `flags.isReplaying` is unreliable.
- `metadata`: **`startTimestamp`** (epoch **seconds**, when the play started), `label`, `trackArtUrl` (Last.fm image, 300×300; **never used**: Sonorune replaces Last.fm, often missing), `artistUrl`, `trackUrl`, `albumUrl`, `userloved`, `userPlayCount`. The Last.fm album details sometimes name a different edition or album.
- `connector`: `id` (`youtube-music`), `label`, `matches`, `js`. The wiki's top-level `connectorLabel` doesn't exist in 3.24.0.
- `controllerTabId`: browser tab ID.

## Field mapping

| Sonorune field | Source, in order of preference | When absent |
|---|---|---|
| Track title | `processed.track` → `parsed.track` | Reject the play (logged) |
| Artist | `processed.artist` → `parsed.artist` | Reject the play (logged) |
| Album | `processed.album` → `parsed.album` | Stored as absent |
| Album artist | `processed.albumArtist` → `parsed.albumArtist` | Stored as absent |
| Duration | `processed.duration` → `parsed.duration` (seconds; fractions kept) | Stored as absent; also when not finite or ≤ 0 |
| Played at | `metadata.startTimestamp` (seconds, if > 0) | `time` (ms) as a fallback, logged; with neither, the play is rejected |
| Artwork URL | `parsed.trackArt`, if it's a usable absolute `https` URL. Never `metadata.trackArtUrl` (Last.fm). | Placeholder artwork |
| Source | `connector.id` | Stored as absent |

Empty or whitespace-only strings count as absent. Values are never invented. `WebScrobblerAdapter` implements this table and turns each play into a provider-neutral `PlayReport`. A `scrobble` with several entries in `data.songs` (cached plays) gives one `PlayReport` per entry.

## Quirks

- **Mixed metadata on track change.** When a track changes, two or more `nowplaying` events arrive within about 1 second. The first combines one song's `uniqueID` with another song's title, artist, album and artwork. Only the latest event (by `time`) is trusted, and `nowplaying` is never persisted. `scrobble` events were never affected.
- **Album filled in late.** The first `nowplaying` for a song can have `album: null`, with the album appearing in the next event.
- **Repeat plays.** Playing a song twice gives two scrobbles with the same `uniqueID` but different `startTimestamp`s, so (startTimestamp, artist, track) tells them apart.
- **No delivery guarantee.** There are no retries and no catch-up after downtime.
- **Occasionally nothing is sent.** In one session (2026-12-03), Web Scrobbler sent the first scrobble and then nothing for a repeat and a following song, while Sonorune was running and answering normally. The cause is unknown and wasn't reproducible: the next session, with the same songs, delivered every scrobble. Sonorune logs `Received a '<event>' webhook` for every event, so a missing line shows that Web Scrobbler didn't send it.
- **Verified end to end (2026-12-03):** four plays of one song were saved as one track with four plays, each with its own start time. Every scrobble arrived exactly halfway through its song.
- **Artwork verified end to end (2026-12-03, M6):** the cover of a newly saved play was downloaded from `yt3.googleusercontent.com` in the background and cached as a complete 544×544 JPEG, once for three plays of the song.

## Test fixtures

`WebScrobblerParserTest` parses every fixture below, so a change in Web Scrobbler's payload shape shows up as a failing test once the fixtures are refreshed from new captures.

Sanitised real payloads live in [`infrastructure/src/test/resources/webscrobbler/`](../../infrastructure/src/test/resources/webscrobbler/). `controllerTabId`, `originUrl` and `userPlayCount` were replaced with neutral values.

| File | Shows |
|---|---|
| `scrobble.json` | Normal scrobble with album, duration, and both artwork URLs |
| `scrobble-unknown-duration.json` | Scrobble with `processed.duration: null` and no Last.fm artwork |
| `nowplaying.json` | Normal `nowplaying` |
| `nowplaying-track-change-glitch.json` | First event after a track change: previous song's metadata with the next song's `uniqueID` |
| `nowplaying-missing-album.json` | `album: null` in both `parsed` and `processed` |
| `nowplaying-non-ascii.json` | Non-ASCII artist (`ADÉLA`), UTF-8 encoded. This is also a track-change glitch event, with `flags.isReplaying: true`. |
| `paused.json`, `resumedplaying.json` | Pause and resume for the same play (same `startTimestamp`) |
