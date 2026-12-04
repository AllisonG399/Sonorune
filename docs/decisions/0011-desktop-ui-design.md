# 0011 – Desktop UI design

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

M7 builds Sonorune's window: what is playing now, the five most recent plays with covers, live updates, and the Web Scrobbler setup.

The maintainer wants the app to feel **unique, clean, and cozy**: warm, a little plant-filled, like reading with music on, with a slight retro feel. It should be as clean as YouTube Music or Last.fm, on a dark brown background, and it must not look AI-generated or generic. The maintainer picked the colors, and the logo uses them too: a record wrapped in leaves, with one leaf forming the tonearm.

The GitHub music card (ADR 0007) is a separate design. It keeps its own light palette and stays exactly as it is. The app doesn't copy the card's style.

## Decision

**Look and feel**

- **Clean first.** One column and generous spacing. Lists are lists, as on YouTube Music and Last.fm.
- **Typography:** the platform sans-serif (Segoe UI on Windows, Arial elsewhere) everywhere, except the "Sonorune" wordmark, which uses Georgia bold. These are system fonts, so nothing is bundled. Section headings are bold and in sentence case ("Recently played"), with no uppercase labels or glyph prefixes.
- **Rows are separated by thin lines:** 1 px, in `muted` at low strength, as in Last.fm's recent tracks. Hovering a row tints it slightly with `surface`.
- **Cozy, slightly retro touches.** They stay restrained, so none of them turns into a gimmick:
  - Covers look like record sleeves: square, with a small 4 px radius and a 1 px hairline edge.
  - A thin double rule under the header, like the liner notes or printed title page of an old record.
  - The warm palette itself: cream text on dark brown, with green and teal as plant accents (selection, logo).
  - Plain, friendly copy, for example: "Nothing played yet. Start a song on YouTube Music; it appears here once it's halfway through."
- **Not done**, because these make interfaces look generated or generic:
  - neon, glows, and drop shadows
  - glass, blur, and gradients
  - bento or card grids
  - pill shapes everywhere; corners stay small, at most 8 px
  - emoji and icon libraries
  - centered hero headlines and marketing copy
  - decorative animation; motion only explains a change

**Palette (design tokens)**

All colors are JavaFX CSS *looked-up colors* defined once, in `styles/theme.css`, and referenced everywhere by name. Restyling changes only that file.

| Token | Color | Use |
|---|---|---|
| `background` | `#29201d` | Window background |
| `surface` | `#56453b` | The now-playing panel, row hover, dropdowns |
| `primary` | `#1c3821` | Selected items, navigation |
| `accent` | `#b06419` | Live indicator, active states, the one important action |
| `brand-peach` | `#e0c0b1` | Logo; decorative highlights |
| `brand-teal` | `#273a3e` | Logo foliage; occasional decoration |
| `muted` | `#97867f` | Secondary text **on the background**, row lines, secondary icons |
| `muted-on-surface` | `#c6bcb3` | Secondary text **on `surface`** (derived: `muted` mixed 50% toward `foreground`) |
| `foreground` | `#f6f2e7` | Headings, primary text |

**Contrast rules** (WCAG ratios, checked when the palette was chosen):

- `foreground` is readable everywhere: 14.2:1 on `background`, 8.1:1 on `surface`.
- `muted` text only on `background` (4.6:1). On `surface` it is 2.6:1, too faint, so text there uses `muted-on-surface` (4.9:1).
- `accent` on `background` is 3.6:1: only for indicators, icons, and large or bold text. It is never used for text on `surface` (2.0:1).
- Text on an `accent` fill must be bold (`foreground` on `accent` is 4.0:1).

**Layout** (one window, about 480 × 720, resizable):

```
 [logo] Sonorune                              ← Georgia wordmark
 ═══════════════════════════════════════      ← thin double rule
┌───────────────────────────────────────┐
│ ┌────────┐  ● Listening now           │     ← surface panel, ~140 px cover
│ │ cover  │  Run Away to Mars          │       (the latest play when
│ │        │  Talk · Run Away to Mars   │        nothing is live)
│ └────────┘                            │
└───────────────────────────────────────┘
 Recently played
 ┌──┐ Run Away to Mars             2 min ago  ← 48 px cover, title,
 └──┘ Talk · Run Away to Mars                   artist · album
 ───────────────────────────────────────      ← thin row line
 ┌──┐ Somewhere Only We Know  Yesterday 19:19
 └──┘ Keane · Hopes and Fears
 …
 Web Scrobbler setup  ▸                       ← collapsible
```

**Behaviour**

- **The now-playing panel** is labelled "● Listening now" (accent dot) or "Paused" (muted dot). When nothing is live, it shows the latest play, labelled "Last played · 3 min ago". It is hidden only when nothing has ever been played. A song gives way to the last play once its playback state expires (ADR 0007), because Web Scrobbler sends nothing when a tab closes.
- **Times** are relative, then dated: "just now", "3 min ago", "2 h ago" (today); "Yesterday 21:14"; then "Dec 1". They are refreshed as time passes.
- **States** are designed, not left blank:
  - starting: a quiet "Loading…"
  - empty: the plain sentence above, with the setup section open
  - error: what went wrong and what to do, never a stack trace
- **Missing covers** get a placeholder that the app draws: a `surface` square with a muted `♫`. Nothing is bundled.
- **The webhook URL** lives in a collapsible "Web Scrobbler setup" section at the bottom. It opens automatically on first start (no history yet) and when the receiver has a problem. Its Copy button is a rectangle with a small radius, not a pill.

**Logo**

- The logo mark is shown next to the "Sonorune" wordmark in the header and used as the window and taskbar icon. It is loaded from one replaceable file, `app/src/main/resources/images/logo.png` (square, transparent PNG, 512 × 512 or larger). Until that file exists, the wordmark stands alone.
- The logo is the maintainer's own artwork, so it may live in the repository. The MIT license (ADR 0004) covers the code. Whether the logo and name get separate brand protection is the maintainer's decision before the first release.

**The GitHub card**

- The card keeps its current design exactly (ADR 0007). Options to restyle the card are a later feature, after the first release.

## Consequences

- Future screens follow the same rules: one column, thin lines, small radii, tokens only, nothing from the "not done" list.
- Restyling, a future light theme, or user themes change `theme.css`, not layouts or code.
- System fonts look slightly different on each operating system. That is the price of shipping no font files.
- Replacing the logo is a file swap.
