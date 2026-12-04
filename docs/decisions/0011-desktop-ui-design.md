# 0011 – Desktop UI design

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

M7 builds Sonorune's window: what is playing now, the five most recent plays with covers, live updates, and the Web Scrobbler setup.

The maintainer wants the app to feel **unique, clean, and cozy**: warm, a little plant-filled, like reading with music on, with a slight retro feel. It should be as clean as YouTube Music or Last.fm, and it must not look AI-generated or generic. The maintainer picked the colors, and the logo uses them too: a record wrapped in leaves, with one leaf forming the tonearm.

The GitHub music card (ADR 0007) keeps its own layout; the app doesn't copy it. Since 2026-12-04 the card uses this ADR's six colors and the Sonorune logo (ADR 0007, built in M9).

## Decision

**Look and feel**

- **Clean first.** One column and generous spacing. Lists are lists, as on YouTube Music and Last.fm.
- **Paper on a gray frame.** The window is the logo's warm gray. The content sits on cream "paper" panels inside it, like a record sleeve's paper insert: one panel for now playing and recently played, one for the Web Scrobbler setup. They are stacked sections of one column, not a card grid.
- **Typography:** the platform sans-serif (Segoe UI on Windows, Arial elsewhere) everywhere, except the "Sonorune" wordmark, which uses Georgia bold. These are system fonts, so nothing is bundled. Section headings are bold and in sentence case ("Recently played"), with no uppercase labels or glyph prefixes.
- **Rows are separated by thin peach lines:** 1 px, as in Last.fm's recent tracks. Rows have a fixed whole-pixel height (66 px), so every line lands on an exact pixel and none of them blurs. Hovering a row tints it peach.
- **Cozy, slightly retro touches.** They stay restrained, so none of them turns into a gimmick:
  - Covers look like record sleeves: square, with a small 4 px radius and a 1 px hairline edge.
  - A thin double rule under the header, like the liner notes or printed title page of an old record.
  - The logo's palette itself: warm gray, cream paper, the deep teal of its leaves for the now-playing panel and the text, and peach lines.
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

Six colors, all from the logo or chosen with it. No other color appears in the app.

| Color | Name | Use |
|---|---|---|
| `#97867f` | record gray | The window background (the logo's record) |
| `#f6f2e7` | cream | The paper panels; the wordmark and double rule on the gray; text on teal |
| `#273a3e` | teal | The now-playing panel (the logo's leaves); song titles, headings, and other main text on paper; the Copy button |
| `#56453b` | brown | Secondary text on paper ("Artist · Album", times, messages); the placeholder behind a missing now-playing cover |
| `#e0c0b1` | peach | Lines between songs, the row hover tint, cover placeholders in the list; secondary text on the teal panel (the logo's circle) |
| `#b06419` | orange | Only the live dot and keyboard-focus outlines (and the record in the logo) |

All colors are JavaFX CSS *looked-up colors* in `styles/theme.css`, in two layers: the six palette colors, then **roles** (`window-bg`, `paper-bg`, `text`, `text-secondary`, `panel-bg`, `row-line`, `action-bg`, and so on) that map to them. `app.css` uses only the roles, so restyling, or a future theme, changes only `theme.css`.

How it got here (2026-12-04): a first dark-brown version with a green panel was hard to read and didn't feel like the maintainer's; two dark schemes built from the logo (brown with teal, and all-teal) were rejected too. The maintainer then dropped the dark brown (`#29201d`) and the green (`#1c3821`) and narrowed the palette to the six colors above.

**Contrast rules** (WCAG ratios):

| Text | on cream (paper) | on peach (row hover) | on teal (panel) | on record gray (window) |
|---|---|---|---|---|
| teal | 10.7:1 | 7.1:1 | – | 3.4:1 |
| brown | 8.1:1 | 5.4:1 | – | 2.6:1 |
| cream | – | – | 10.7:1 | 3.1:1 |
| peach | – | – | 7.1:1 | – |

- Record gray is a mid-tone: no palette color reaches the 4.5:1 that normal text needs on it. So only the large wordmark (Georgia 28 px bold; large text needs 3:1) sits directly on the gray, and all other text is on paper, peach, or teal, where every pair passes AA.
- Orange is never text: 4.0:1 on cream, 2.7:1 on teal. The live dot only repeats its label ("Listening now"), so nobody depends on its color; focus outlines need 3:1 against cream and get 4.0:1.
- Peach lines are decoration (1.5:1 on cream), not information.

**Layout** (one window, 480 × 880, or the screen's height if that is less; resizable. The paper panel scrolls, with a thin flat scrollbar, only when the window is too short):

```
 [logo] Sonorune                              ← 64 px logo, cream Georgia wordmark on gray
 ═══════════════════════════════════════      ← thin cream double rule
╭─────────────────────────────────────────╮   ← cream paper panel
│ ┌─────────────────────────────────────┐ │
│ │ ┌────────┐  ● Listening now         │ │   ← teal panel, ~140 px cover
│ │ │ cover  │  Run Away to Mars        │ │     (the latest play when
│ │ └────────┘  Talk · Run Away to Mars │ │      nothing is live)
│ └─────────────────────────────────────┘ │
│ Recently played                         │
│ ┌──┐ Run Away to Mars        2 min ago  │   ← 48 px cover, title,
│ └──┘ Talk · Run Away to Mars            │     artist · album
│ ─────────────────────────────────────── │   ← thin peach line
│ …                                       │
╰─────────────────────────────────────────╯
╭─────────────────────────────────────────╮
│ Settings  ▸                             │   ← second paper panel, collapsible
╰─────────────────────────────────────────╯
```

**Behaviour**

- **The now-playing panel** is labelled "● Listening now" (orange dot) or "Paused" (peach dot). When nothing is live, it shows the latest play, labelled "Last played · 3 min ago". It is hidden only when nothing has ever been played. A song gives way to the last play once its playback state expires (ADR 0007), because Web Scrobbler sends nothing when a tab closes.
- **Times** are relative, then dated: "just now", "3 min ago", "2 h ago" (today); "Yesterday 21:14"; then "Dec 1". They are refreshed as time passes.
- **States** are designed, not left blank:
  - starting: a quiet "Loading…"
  - empty: the plain sentence above, with the setup section open
  - error: what went wrong and what to do, never a stack trace
  - unexpected error in the window: a paper banner above the content, with an orange edge as the indicator, bold teal text, and a "Dismiss" link (ADR 0013)
- **Missing covers** get a placeholder that the app draws: a peach square with a brown `♫` in the list, a brown square with a peach `♫` in the teal panel. Nothing is bundled.
- **The webhook URL** lives in a collapsible **Settings** section (with the background setting of ADR 0012 below a thin line), a second paper panel directly below the list (not pinned to the bottom of the window, which left a large gray gap when there were few plays). Its title is the open/close control, with a `▸`/`▾` text glyph. It starts closed, opens automatically on first start (no history yet) and when the receiver has a problem, and never closes by itself, so the window doesn't jump while someone is using it. Its Copy button is a teal rectangle with a small radius and cream bold text, not a pill.

**Logo**

- The logo mark is a teal disc with an **orange** record (cream grooves) wrapped in peach vines, in the app's own colors. It went through three versions on 2026-12-04: a peach circle with a gray record, a teal disc with a gray record, and this one, chosen because the orange record stands out on the gray window and stays recognisable at taskbar and tray size (a cream record was considered, but it blends with the cream wordmark beside it). The orange here is the logo's, a brand color; in the interface itself orange stays limited to the live dot and focus outlines. It is shown at 64 px next to the 32 px "Sonorune" wordmark in the header, and used as the window, taskbar, and tray icon. It is loaded from one replaceable file, `app/src/main/resources/images/logo.png`: a square, transparent PNG, 512 × 512 or larger. The maintainer's 2048 × 1617 original is cropped to its visible edges and stored as a 1024 × 1024 square, so it fills its space and the icon isn't stretched. Without that file, the wordmark stands alone.
- The logo is the maintainer's own artwork, so it may live in the repository. The MIT license (ADR 0004) covers the code. Whether the logo and name get separate brand protection is the maintainer's decision before the first release.

**The GitHub card**

- The card keeps its layout but takes the app's six colors and shows the Sonorune logo instead of the initials (decided 2026-12-04, ADR 0007; built in M9). User-selectable card styles are a later feature, after the first release.

## Consequences

- Future screens follow the same rules: one column, paper on the gray frame, thin lines, small radii, role tokens only, the six colors only, nothing from the "not done" list.
- JavaFX's built-in control colors (`-fx-base`, `-fx-accent`, `-fx-focus-color`) are pointed at the roles in `theme.css`, and the focus glow is turned off. Focus outlines (orange) use `:focus-visible`, so they appear for keyboard navigation but not after a click or at startup. Buttons, text fields, and scroll bars are restyled flat in `app.css`, because JavaFX's default look uses gradients.
- Restyling, a future light theme, or user themes change `theme.css`, not layouts or code.
- System fonts look slightly different on each operating system. That is the price of shipping no font files.
- Replacing the logo is a file swap.
