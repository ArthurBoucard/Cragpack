# 04 · Design system

Direction C, "field kit": chalk and charcoal, condensed caps for structure, sharp corners, one orange for doing.

- **Values:** `design/tokens/cragpack.tokens.json`. `:designsystem:generateTokens` turns it into Kotlin, so a value lives only there.
- **Visual reference:** the canvas page "Direction C · final" (https://claude.ai/artifact/WmKjv8J1CnA4mA8kMc1rLx#page-final), and the PNGs exported from it in `design/screens/{dark,sunlight}/`. PNGs of screens that weren't redrawn are marked "layout only": trust their layout, not their look.
- Mock `px` = `dp`/`pt` one to one.

Every screen is made only from these pieces.

## Rules

1. **Accent (orange) is for doing:** actions, sent ticks, "now", progress. Never a warning.
2. **Ink outline = tappable, ink fill = selected, orange fill = doing.** Outlines are 1.5 wide (`size.outline`).
3. **A dashed outline means missing or not done yet:** a gear gap, not saved, edits to sync, empty states.
4. **Offline dot:** full = saved · half = partly saved · ring filling up = saving (0–100) · empty = not saved. The ↓ icon is only ever the Download *action*.
5. **Sync status pill** (top bar centre), one of:
   - `✓ Synced`
   - `cloud-off On this phone` (no account)
   - `N edits to sync` (dashed)
   - `◐ 14/18 saved`
   - `Saving 62%`
   - `Paused` (dashed)
6. **Grades:** the colour band is the grade's first digit (see below). The tag always shows the grade text too, so colour is never the only signal.
7. **People:** one colour per climber, given in join order (5 colours, then repeat).
8. **One primary action per screen**, in the dock.
9. **Sizes:** tap targets are 44 or more (52 by default), and text is 13 or more.
10. **Themes:** Dark and Sunlight (Auto follows the system). Banners, photo surfaces and the media viewer stay dark in both. The recap sheet stays light in both.
11. **Safe areas:** content starts below the status bar, and the dock sits above the home indicator (use the OS insets: Compose `WindowInsets`). Scrolling lists end with enough bottom padding to clear the dock (dock bottom + 88).
12. **Overlays:** a bottom sheet for choices and short forms, a dialog only to confirm something that can't be undone, a toast for a quick result with Undo.
13. **Danger red** is only for destructive actions: delete, remove, leave.
14. **Icons:** Lucide plus the Cragpack climbing set, all in `design/icons/svg`: 24 grid (18 small), stroke 2, round caps and joins, no fill. The star fills when on. New icons are drawn from the real object on the same grid, then turned into code with `node tools/lucide-to-vector.mjs`.
15. **Climbing words only where they matter** (crag, projects, send, flash, beta). Everything else stays plain.
16. **New value? Add a token first**, in the JSON.

## Colour roles

| Token | Dark | Sunlight | Use |
|---|---|---|---|
| bg | #161616 charcoal | #ecebe6 chalk | Screen background |
| ink | #ecebe6 | #161616 | Main text, icons, outlines |
| ink2 | #a8a59d | #57554f | Secondary text, labels |
| surface | ink 7% | ink 6% | Quiet fill: notes, inputs |
| surface2 | ink 14% | ink 12% | Tracks, quantity box |
| line | ink 16% | ink 16% | Hairline rules between rows |
| raised | #222220 | #f7f6f2 | Sheets, dialogs, toasts, gear tags, lifted cards |
| solid / onSolid | #ecebe6 / #161616 | #161616 / #ecebe6 | Selected chip, dock |
| accent / onAccent | #ff7a1a / #161616 | same | Actions, ticks, now, progress |
| accentInk | #ff8a33 | #a34400 | Accent used as text, or as a small mark on the background (filled star, sent tick): plain accent on chalk is 2.2:1 |
| danger / dangerInk / onDanger | #ff7a6b / #ff8f82 / #161616 | #b3261e / #b3261e / #fff | Destructive only |
| banner | #232321 | #161616 | Contour banner, trip card without a photo |
| peg / pegDot | #1c1c1a / ink 13% | #e0ded7 / ink 20% | Gear pegboard and its holes |

No warm browns anywhere. `bannerLine` (#ecebe6) draws the contours.

## Grade bands

| Band | Colour | Boulder (Font) | Route (French) | Boulder (V) | Route (YDS) |
|---|---|---|---|---|---|
| 1, 2 | soft lilac #d9cdef | 1 – 2+ | 1a – 2c | VB | 5.0 (from French 1a – 2c; a stored 5.0 is band 3) |
| 3, 4 | soft pink #f2b6c6 | 3 – 4+ | 3a – 4c | VB – V0+ | 5.0 – 5.6 |
| 5 | light green #a6d98c | 5 – 5+ | 5a – 5c | V1 – V2 | 5.7 – 5.9 |
| 6 | blue #6aa5e0 | 6A – 6C+ | 6a – 6c+ | V3 – V5 | 5.10a – 5.11c |
| 7 | red #e2604f | 7A – 7C+ | 7a – 7c+ | V6 – V10 | 5.11d – 5.13a |
| 8 | black #161616 (chalk text, ink outline) | 8A – 8C+ | 8a – 8c+ | V11 – V16 | 5.13b – 5.14c |
| 9 | gold gradient #f7dc7e → #d9a531 → #b9841c | 9A | 9a – 9c | V17 | 5.14d – 5.15d |

Text on bands 1–7 and 9 is #161616. The full Font↔V and French↔YDS tables and sort indexes are in `data/grades.json`. V grades on their own: VB counts as band 3.

## Type

One family, Archivo, used at two widths, plus JetBrains Mono for numbers.

- **Caps (Archivo condensed, wdth 75, 800, upper case):** structure you navigate by. Screen titles, section headers, tabs and the dock, buttons, chips, field labels. These are the tokens with `textCase: uppercase`. `CtText` sets anything in the condensed family upper case, so strings stay in sentence case in code. Grade tags opt out (`caps = false`): French grades are lower case.
- **Text (Archivo, normal width):** everything you read, in sentence case. Names, notes, meta.
- **Mono (JetBrains Mono):** numbers only. Counts, times, sizes, dates, codes. Never words.
- No serif, no handwriting font.
- **Text size (dynamic type):** text follows the phone's text size, up to 2×. Text wraps and boxes grow (heights are minimums). Labels in fixed-size controls (dock, day tiles, chips, segmented, grade and status tags, the sync pill, buttons, the top-bar centre) stop at 1.3× (`ControlTextScale`) and stay on one line. Where one still doesn't fit (dock tabs, segmented options, beta thumbs) it shrinks to fit (`shrinkToFit`). The share image ignores it. Check at 200% on a 360-wide phone, in English and French.

| Style | Font | Size / weight | Use |
|---|---|---|---|
| h1 | caps | 46 / 800 | Screen title (TRIPS, GEAR) |
| h3 | caps | 24 / 800 | Sheet and dialog title |
| title | caps | 20 / 800 | Centred top-bar title in forms |
| section | caps | 15 / 800 | Section header over a 2-wide rule, buttons, chips, tags |
| tab | caps | 13 / 800 | Dock tabs, field labels |
| titleXl | text | 32 / 800 | Name on a banner (trip, boulder) |
| h2 | text | 24 / 800 | Name on a smaller card |
| rowName | text | 17 / 600 | List row names |
| body | text | 15 / 500 | Default |
| label | text | 13 / 600 | Meta. The smallest size allowed |
| bigXl | mono | 30 / 700 | Hero number (7/18 sent) |
| big | mono | 26 / 700 | Number in a tile |
| mono | mono | 13 / 500 | Numbers in running text |

## Sizes and shapes

- **Tap targets and gaps:** tap 52, small tap 44, screen edge 16, gap 8.
- **Component heights:** dock 64, input 56, row 72, slim row 64.
- **Lines:** outline 1.5 (`outlineStrong` 2.5 for focus, a selected radio row, your own recap card), section rule 2, row rules are hairlines in `line`.
- **Radii:** sm 6 (grade tags, small tags, dock tab, day tiles), md 10 (buttons, inputs, tiles, dashed rows, dock), lg 16 (cards, banners, photos, sheets, dialogs).
- **Round things:** the sync status pill is the only pill. Circles only for avatars and the offline dot. Everything else is a rounded rectangle.
- **List rows have no boxes:** they sit on the background, separated by hairline rules.

## Textures

Each texture has one place. Nowhere else.

- **Contour lines, only in dark banners.** The boulder detail banner (about 222 tall, status bar included) and trip banners and cards without a cover photo: `PhotoSurface(seed = id)`, drawn by `Modifier.contourLines` (`Contours.kt`, tested against the mocks' JS). Generated from the objective or trip id, so each one is stable and different. Below 140 tall the rings tighten (scale = height / 140):
  - Seed a mulberry32 rng with the FNV-1a hash of the id.
  - One centre at x = w·(0.2–0.8), y = h·(0.15–0.85).
  - 5 harmonics i = 1..5, each with amplitude (0.08–0.28)/i and a phase.
  - 16 rings, k = 1..16, base radius (6 + 15k)·scale. Each ring has 91 points over θ: r = base · (1 + Σ a·sin(iθ + p + 0.05k)), x = cx + 1.4·r·cos θ, y = cy + r·sin θ.
  - Every 4th ring is an index line: `bannerLine` at 26%, 1.5 wide. The others are 13%, 1 wide.
  - Title, grade tag and sector sit on the banner exactly as they would on a photo.
- **Pegboard dots, only behind the Gear board.** `Modifier.pegboard()`: `peg` ground with `pegDot` holes on an 18 grid, ink rule on top, edge to edge. Gear tags hang on it and keep their hook hole.

## Dock

- 5 equal columns. Each has an icon over a 13 `tab` label: Trip (crag), Project (star), Plan (calendar), Gear (quickdraw), Log (notebook-pen).
- The current tab is an inset block in the screen colour (`bg`, radius sm). The dock itself is radius md.
- `CtaDock` and `LogDock` replace it when a screen has one primary action.

## Gear kinds

Quick-add kinds, each with its icon: crashpad, brush, chalk bag, tape, quickdraws (tile label "Draws", so it fits on 360dp), cams, rope, helmet, first aid, guidebook. Plus "Other" with a free-form name (tag icon, dashed tile). Personal gear (harness, shoes) is left out.

Add gear shows them as a 4-column `CtOption` grid above the name. Picking one fills the name with its default ("Crash pads") unless the user typed their own. The button reads "Add 3 crash pads".

## Components

| Component | Shape and variants |
|---|---|
| `CtIconButton` | 1.5 ink outline, radius md; `accent` fill, `todo` = dashed (invite); sm 44, xl 76 |
| `CtButton` | caps `section` label, radius md; solid, `accent`, ghost (outline), danger, danger solid; md 48, sm 40, wide 56 |
| `CtChip`, `ChipRow` | radius sm, outline; the selected one is ink-filled |
| `CtSegmented` | 2–4 options in one outlined box, radius md; selected = ink fill. Past 4 (a day picker on a long trip) use chips that wrap |
| `CtTextField`, `CtFieldLabel` | caps `tab` label above, 56 high, radius md, 1.5 ink outline, no fill; multiline for notes. `CtFieldLabel` alone labels a group of choices (Grade, Sector) |
| `CtSwitchRow` | the on state is accent |
| `CtStepperRow` | − value +, value in mono |
| `CtRadioRow` | the selected row gets an ink outline |
| `GradePicker` | 4 columns of square grade tags; the selected one gets an outline ring |
| `SyncStatusPill` | the only pill; states in rule 5; `todo` = dashed |
| `StatusTag` | small tag, radius sm, with the offline dot; `todo` = dashed |
| `NowBadge` | accent tag, radius sm, "Now · day 2/5" |
| `GradeChip`, `GradeTag` | square colour tags, radius sm, grade text always shown |
| `GradePyramid` | bars per band, length = value |
| `Avatar`, `AvatarStack` | circles 26 / 36 / 52; overlap −10 with a `ring` |
| `SectionHeader` | caps `section` title over a 2 ink rule; optional mono count and `label` note on the right ("Bas Cuvier  4 planned"). Starts every list section: Upcoming, Past, sectors, Beta, Notes, Crew, Sent |
| `LabelRow` | boxless row with a caps `tab` label on the left (Want, Sent) and anything after it; hairline rule below |
| `NoteRow` | a climber's note: avatar 26 and text, no box; your own notes open to edit |
| `ListRow` | no box, hairline rule below; leading (grade tag, avatar, icon), title + meta, trailing action; `todo` = dashed box |
| Projects row | square grade tag, name, sector, avatar stack of who wants it |
| `CtOption` | big choice tile, radius md, icon over a caps `tab` label; `selected` = ink fill, `todo` = dashed (Add beta types, gear kinds) |
| `GearTag` | 140 high, radius md, hook hole at the top; kind icon, mono claimed/needed, name, then Bring 1 or who brings it; `raised` when complete, dashed on `peg` while missing. Two per row on the pegboard |
| `StatTile` | radius md, caps label on top, mono number at the bottom with a short line under it ("6 planned", "Crash pads missing") |
| `PhotoSurface` | radius lg, always dark, scrim: 55% at the top (top bar), clear from 30 to 45%, 70% where the title starts, 90% at the bottom; contour banner when there's no photo |
| `BetaThumb` | 108×128, radius md; `add` variant dashed; online-only dot |
| `SegmentedProgress` | accent on a `surface2` track |
| `DayTabs` | day tiles, radius sm: weekday (or Today), day number in mono, sector or Rest; share the width, scroll when they don't fit |
| drag and drop | `Modifier.dropSlot`: dashed accent slot where the row will land; lifted card on `raised` tilted −3°. Plan rows: grip, grade tag, name, then who wants it or Sent |
| `TrayPanel`, `TrayPick` | the floating unplanned tray: a `raised` panel with an ink outline and shadow, caps title + mono count, picks scrolling sideways; each pick has a + |
| `TabDock` | see Dock; takes (label, icon) pairs |
| `CtaDock` | slide to confirm: drag the accent knob to the far end, or tap its right half; caps label |
| `LogDock` | Attempt / Sent / Flash; the chosen one is accent |
| bottom sheet | `raised`, radius lg on top, grab handle, caps title row with ✕ |
| confirm dialog | `raised`, radius lg; caps title, short consequence text, Cancel + danger |
| toast | `raised`, icon, message, Undo; above the dock |
| `EmptyState` | dashed box, radius md: title + one action |
| skeleton | loading placeholder with a shimmer |

## States

- **Pressed:** scale 0.97.
- **Focus:** an `outlineStrong` (2.5) ink outline.
- **Disabled:** 40% opacity, no touch.
- **Loading:** skeleton rows.
- **Errors:** never shown in red text. Use a dashed row explaining what's wrong plus one action (see Storage full).
