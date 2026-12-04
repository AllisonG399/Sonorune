# The GitHub music card

Sonorune renders the music card for the maintainer's GitHub profile and publishes it there ([ADR 0007](../decisions/0007-github-music-card.md), M9). This page records the **original** card's layout, taken from the Node.js script (`scripts/generate-lastfm-card.js` in the profile repository) and its output (`assets/currently-listening.svg`). Since 2026-12-04 the card is redesigned to look like Sonorune (ADR 0007), so this is the reference for what it shows (content, sizes, text limits, escaping, profile constraints), not for how it looks. The new design is added below once it is agreed from the previews.

## The new design (M9)

`SvgCardRenderer` (`infrastructure.github`) draws the card in Sonorune's design language and six colors (ADR 0011). The maintainer approved this design on 2026-12-04 from a preview rendered with real listening history and shown in headless Edge as an `<img>`, the way GitHub displays it. The coordinates are in the renderer; the structure is:

| Part | Look |
|---|---|
| Canvas | 900 × 620, rounded, record gray `#97867f` |
| Header | The logo (56 px) and "Sonorune" in Georgia bold, cream, over a thin cream double rule |
| Paper | Cream `#f6f2e7` panel holding everything else |
| Top panel | Teal `#273a3e`: the cover (144 px, rounded), the state ("● Listening now" with an orange dot, "● Paused" with a peach dot, or "Last played"), the title (cream, bold, 32 characters at most), and "Artist · Album" (peach, 52 at most) |
| List | "Recently played" (teal, bold); up to five rows with a 32 px thumbnail cover, the title (teal, bold, 40 at most), and "Artist · Album" (brown, 46 at most), separated by thin peach lines; no times (ADR 0007) |
| Missing cover | A drawn placeholder with "♫": brown with a peach note in the panel, peach with a brown note in the list |
| Empty card | "Nothing played yet" in the panel and "No other songs yet." below |

- **Images** are shrunk before embedding (`CardImages`): the top cover to 288 px and thumbnails to 64 px (twice their size, for sharp high-resolution screens), as JPEG; the logo to 112 px as PNG with transparency. A full card is about 25 KB instead of several hundred.
- **Text** goes through `CardText`: characters XML forbids are removed, text is cut by code points with "...", then escaped. The card's `<title>` describes it for screen readers ("Listening now: Hero by David Kushner").
- **Same card, same file:** rendering is deterministic, so an unchanged card is never published again.
- **Links:** the top song and each row link to a YouTube Music search for "title artist".

## Publishing (M9)

`GitHubContentsPublisher` puts the card into the destination file through GitHub's contents API:

1. `GET /repos/{owner}/{repo}/contents/{path}?ref={branch}` reads the current file and its version (`sha`). A folder at that path is refused; a missing file is created.
2. If the file already holds exactly this card, nothing more happens: no empty commit.
3. Otherwise `PUT` the same path with the card (base64), the branch, the commit message "🎵 Update currently listening", and the version read in step 1. A conflict (the file changed in between) gets one more try.

The token goes only in the `Authorization` header; redirects are not followed; replies are capped at 2 MB; requests time out after 5 s (connect) and 15 s (whole request). The tests use a fake GitHub on the local machine that keeps files and versions like the real API, never the real GitHub.

## The original card (reference)

### Canvas

- SVG, `width="900" height="620" viewBox="0 0 900 620"`.
- **Frame:** `rect x=4 y=4 width=892 height=612 rx=28`, filled with the *frame* color, stroke *border* 3 px.
- **Inner surface:** `rect x=24 y=24 width=852 height=572 rx=20`, filled with the *surface* color.

### Top section: the current or latest song

| Element | Position and style | Content |
|---|---|---|
| Cover | `image x=55 y=55 220×220`, `preserveAspectRatio="xMidYMid slice"`, clipped by `clipPath#albumClip` (`rect 55,55 220×220 rx=18`) | The cover as a base64 `data:` URI |
| Cover placeholder | `rect 55,55 220×220 rx=18` in the *placeholder* color, plus `text "♫"` at `x=165 y=180`, `text-anchor=middle`, Georgia 48, in the *surface* color | Shown when there is no cover |
| Vertical divider | `line x=310 y=55 → 275`, *border*, 2 px | |
| Heading | `x=350 y=82`, Arial/Helvetica/sans-serif 17, bold, `letter-spacing=2`, *accent* | `♫ CURRENTLY LISTENING` |
| Title | `x=350 y=145`, Georgia/serif 31, bold, *text* | Song title, at most 34 characters |
| Artist | `x=350 y=180`, sans-serif 20, *artist* color | Artist, at most 30 characters |
| Album | `x=350 y=210`, sans-serif 15, *muted*; left out when unknown | Album, at most 32 characters |
| Status | `x=350 y=252`, sans-serif 14, weight 600, *accent* | `● Listening now` or `✦ Recently played` |
| Signature | was `text "AG"` at `x=850 y=585`, `text-anchor=end`, Georgia 24 italic bold, *placeholder* color, opacity 0.65 | Becomes the Sonorune logo at the same corner (size and opacity agreed in the preview) |

### Bottom section: recently played

| Element | Position and style | Content |
|---|---|---|
| Divider | `line x=70 → 830 y=315`, *border*, 2 px | |
| Heading | `x=70 y=355`, sans-serif 16, bold, `letter-spacing=1.5`, *accent* | `♫ RECENTLY PLAYED` |
| Rows (up to 5) | baseline `y = 395 + 39 × index` (395, 434, 473, 512, 551) | One per play, newest first, without the song shown on top |
| ↳ Number | `x=70`, sans-serif 13, bold, *accent* | `01` … `05` |
| ↳ Title | `x=110`, sans-serif 14, weight 600, *text* | At most 34 characters |
| ↳ Artist | `x=500`, sans-serif 14, *muted* | At most 25 characters |
| ↳ Rule | `line x=70 → 830 y = row + 14`, *border*, 1 px, opacity 0.65 | |
| ↳ Link | the number, title, and artist are wrapped in one `<a href=… target="_blank">` | YouTube Music search for "title artist" (was the Last.fm page) |

### Text rules

- **Truncation:** longer text is cut to `max − 3` characters plus `...`. Sonorune counts Unicode code points rather than UTF-16 units, so an emoji or other character outside the basic range is never cut in half.
- **Escaping:** `&`, `<`, `>`, `"`, and `'` are escaped in all text and attribute values. Song details come from web pages, so this prevents broken or injected markup.
- **Which songs** (`BuildMusicCard`, M9): the top shows the song playing now ("Listening now", or "Paused") if there is one, otherwise the most recent play ("Last played"). The list shows the five most recent plays without the one on top. A live song that Web Scrobbler has already saved (it scrobbles halfway through) isn't listed twice; an earlier play of the same song is a different play and stays. A closed tab stops counting as live once the song's duration has passed (ADR 0007).

### Colors

The original script used nine named colors. The Java renderer keeps the same *roles* and maps them to the app's six colors (ADR 0011). The mapping is agreed with the maintainer from a rendered preview (M9, step 4); this table records the original for reference.

| Role | Original | Used for |
|---|---|---|
| frame (`background`) | `#4c4c34` | Outer card |
| surface | `#f6f3f1` | Inner panel; the ♫ in the placeholder |
| border | `#b5b18f` | Frame stroke, dividers, row rules |
| text | `#413933` | Song titles |
| artist (`highlight`) | `#743014` | Artist on top |
| muted | `#756F6C` | Album on top; artists in the list |
| accent | `#4c4c34` | Headings, status, row numbers |
| placeholder (`hover`) | `#b5b18f` | Cover placeholder; the "AG" signature |
| `dark` | `#442d1c` | Unused |

## Limits of a profile image

GitHub shows profile images through its image proxy as a plain `<img>`. So:

- the cover and the logo must be embedded in the SVG; external images don't load
- links inside the SVG can't be clicked on the profile page itself; they work only when the SVG file is opened directly
- fonts can't be embedded reliably, so the card uses widely available fonts (Georgia, Arial or Helvetica, then the system sans-serif)
