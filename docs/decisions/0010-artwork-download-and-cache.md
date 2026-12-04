# 0010 – Downloading and caching album artwork

- **Status:** Accepted
- **Date:** 2026-12-03

## Context

The MVP shows the five most recent plays *with album artwork*, and the GitHub card (ADR 0007) embeds the current cover. Since M5, each track stores the URL of its cover (`track.artwork_url`): the page's own artwork from YouTube Music, if it is a usable HTTPS URL (ADR 0006, integration guide).

Downloading must never slow down or endanger recording plays: Web Scrobbler never retries, and the scrobble is saved before the reply (ADR 0008). CLAUDE.md requires HTTPS, timeouts, a maximum download size, checking that a download really is an image, and not trusting arbitrary remote URLs. The URLs come from webhook payloads, which are authenticated (ADR 0005) but ultimately describe whatever page the browser shows.

So far every page artwork URL has been on `yt3.googleusercontent.com`, and every image JPEG or PNG. Web Scrobbler also sends a cover URL it looked up on Last.fm (`metadata.trackArtUrl`, on `lastfm-img.freetls.fastly.net`), but **Sonorune replaces Last.fm and never contacts it**: no account, no API, and no images. JavaFX, which draws the window, can't display WebP.

A future Last.fm-style dashboard (outside the MVP) would want covers for songs played long ago, and remote artwork URLs can stop working, for example when a video is removed.

## Decision

**Two ports, two jobs** (in `core.ports`, as CLAUDE.md asks for separate interfaces):

- `ArtworkProvider` downloads an image for a URL.
- `ArtworkCache` stores and finds downloaded images.
- `ArtworkService` (`core.application.service`) combines them: `artworkFor(url)` returns the cached file, or downloads and stores it.

**When**

- Artwork is fetched **after** a play is saved and the webhook answered: `ArtworkService` is a `PlayListener` (M5) that queues the download on its own single background thread. Nothing artwork-related runs on the webhook thread or the JavaFX Application Thread.
- A URL that failed isn't tried again for an hour, so a dead URL isn't requested on every play.
- Artwork failures are logged and never affect recording. Without a cover, the UI (M7) and card (M9) show a placeholder they draw themselves, so no third-party image is bundled.

**Which URLs (host allowlist)**

- Only HTTPS, and only these hosts:
  - `*.googleusercontent.com` and `*.ytimg.com` (YouTube, YouTube Music)
- Last.fm's hosts are deliberately **not** allowed, and Web Scrobbler's Last.fm cover URL is never used (decided 2026-12-03, before this ADR was merged: Sonorune exists to replace Last.fm). A song without usable page artwork shows the placeholder.
- Any other URL is skipped and logged. Adding a host is a deliberate change with a test.
- Redirects are followed only to HTTPS URLs on allowed hosts.
- Timeouts: 5 seconds to connect, 10 seconds for the whole download. At most **5 MiB**, enforced while reading, not by trusting `Content-Length`.

**Which images**

- Only **JPEG and PNG**, recognised by their first bytes (magic bytes), never by the server's `Content-Type`. Anything else (WebP, HTML error pages, SVG) is rejected. Supporting WebP would need an image library and a conversion step, so it's left for if a source starts serving it.

**The cache**

- Files live in `artwork/` inside the data folder (`AppDataPaths`).
- Each file is named by the **SHA-256 of its URL**, plus `.jpg` or `.png`. The same URL is downloaded once, however many tracks or plays use it.
- Each file is written atomically: a temporary file, then a move (as for settings, ADR 0008). Stores are serialized, and a file that already has the same bytes isn't rewritten: on Windows, replacing a file fails while another thread replaces it or the window reads it.
- **Every cover is kept; there is no size limit.** Covers are stored once per distinct URL, about 50 KB each, which comes to roughly 250 MB a year for a heavy listener. Keeping them preserves covers whose URLs stop working, which a future dashboard would need. The folder is a plain cache: deleting it is safe, and covers are downloaded again on demand wherever their URLs still work.

## Consequences

- Recording plays never waits for, or fails because of, artwork.
- A cover appears a moment after its play is saved: the background download usually takes well under a second.
- A source that moves its artwork to a new host shows placeholders until that host is added to the allowlist.
- Songs whose page has no usable artwork show the placeholder, even if Web Scrobbler found a cover on Last.fm. In the spike, the page artwork was present for every song.
- Disk use grows slowly with distinct songs. A limit, or a "clear cache" option, can be added later behind the `ArtworkCache` port without changing anything else.
- Cached artwork belongs to its owners: it stays in the user's own data folder and is never committed, bundled, or published (except by the user's opt-in GitHub card, ADR 0007).
