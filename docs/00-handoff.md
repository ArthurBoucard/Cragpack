# Cragpack — build handoff

Cragpack is a collaborative trip planner for climbers: pick objectives, plan each day, take the beta offline, log what everyone sent, and share a recap. This pack has everything needed to start building the app.

**Name:** Cragpack (earlier working name: ClimbTrip). Domain, store names and trademark are still to be confirmed (see D13 in `docs/02-decisions.md`).

**Status:** design v1 is complete for the core app (31 screens, dark and sunlight themes). The tech stack is Kotlin Multiplatform; the backend and sync engine are still to be chosen (see `docs/06-tech-spec.md`).

## Start here (reading order)

| # | Read | Why |
|---|---|---|
| 1 | `docs/01-product-brief.md` | What the app is, who it is for |
| 2 | `docs/02-decisions.md` | Every product decision already made. Don't reopen these without the product owner |
| 3 | `design/flows-overview.png` | All screens laid out as user flows, in one image (old look: read it for the flows only) |
| 4 | `docs/03-screens-and-flows.md` | Each screen: purpose, where it comes from, where it goes |
| 5 | `docs/04-design-system.md` | Rules, tokens and components (Direction C), with a link to the design canvas |
| 6 | `docs/05-data-model.md` | Proposed entities and fields |
| 7 | `docs/06-tech-spec.md` | Architecture, offline and sync, auth, media, open technical choices |
| 8 | `docs/07-build-plan.md` | Phased plan, open design gaps, out of scope |

## What's in the pack

```
README.md                  this file
docs/                      the seven documents above
design/
  flows-overview.png       every screen, grouped into 11 flows (arrows = what the user taps); old look
  design-system.png        the first design system page; old look, superseded by docs/04
  screens/dark/            31 screens, dark theme (PNG, 2x, 390×844 pt); see "Design source" below
  screens/sunlight/        the same 31 screens, sunlight (light) theme
tokens/
  cragpack.tokens.json    all colours, grade bands, type, sizes, radii (W3C design-tokens format)
icons/
  svg/                     the 38 icons used, one SVG each (Lucide, ISC licence)
  icons-sprite.svg         the same icons as one sprite
  LICENSE-lucide.txt
data/
  grades.json              Font, V and French grade lists with colour band and sort index
```

## The ten rules to keep in mind

1. **Local first.** No account is needed to plan. Data lives on the phone. The app asks for an account only when an action needs other people or the cloud: invite, join, share a link, sync devices.
2. **Offline at the crag.** Every screen works without signal. Status is always visible in the top bar: Synced, On this phone, edits to sync, Saving %, Paused.
3. **Orange means "do":** actions, sent ticks, "now", progress. It is never used for warnings.
4. **A dashed outline means missing or not done yet**: a gear gap, not saved, edits waiting to sync, empty states.
5. **Grades are stored exactly as entered** (Font, V or French). The colour band is the grade's first digit; V uses its Font equivalent.
6. **One primary action per screen**, in the dock at the bottom.
7. **Tap targets are 44 pt or more (52 by default), and text is 13 pt or more.** The app is used with chalky fingers in sunlight.
8. **Two themes: dark and sunlight.** Photos and the video viewer stay dark in both.
9. **Icons are Lucide**, never text symbols.
10. **New UI is built only from the design-system components and tokens.** A new value becomes a token first.

## Design source

The UI follows Direction C ("field kit"), drawn on the design canvas (https://claude.ai/artifact/WmKjv8J1CnA4mA8kMc1rLx, page "Direction C · final"; shared by the product owner). `docs/04-design-system.md` holds its rules and tokens.

Seven screen pairs in `design/screens/` are exported from that page and show the current look: 01 Trips home, 02 Trip overview, 03 Projects, 04 Day planner, 05 Boulder detail, 06 Gear board, 23 Add gear. The other screens are from the first design: trust their layout and content, not their look (`docs/03-screens-and-flows.md`).

## Fonts

| Use | Family | Source |
|---|---|---|
| Text | Archivo, normal width (400–900) | Google Fonts, one variable file (wdth, wght) |
| Caps: titles, sections, tabs, buttons, labels | Archivo, condensed (wdth 75) | same file |
| Numbers | JetBrains Mono (400–700) | Google Fonts |

Both are open-licence (SIL OFL) and can be bundled with the app.
