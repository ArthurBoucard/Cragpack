# 07 · Build plan

The order follows the local-first design. You get a working solo app first, then accounts and sharing on top, so nothing has to be rebuilt.

## Phase 0 · Foundations

- [ ] Check that the name Cragpack is available (domains, stores, trademark) before using it in bundle IDs and URLs
  - Web search done (Nov 2026, D13); domains, stores and trademark are Phase 5's "Secure the name"
- [x] KMP project, CI, iOS + Android app shells, decide the UI toolkit (see tech spec §1)
- [x] Bundle the fonts (Archivo, JetBrains Mono). Generate theme constants from `tokens/cragpack.tokens.json` (dark + sunlight)
- [x] Import `icons/svg/` as vector resources
- [x] Build the component library from `04-design-system.md`, and check each component against `docs/04-design-system.md` and the design canvas in both themes
- [x] Grade module from `data/grades.json`: band, sortIndex, Font↔V display
- [x] Local database and schema from `05-data-model.md`, with a local user created on first launch

## Phase 1 · Solo app, offline, no account

Screens: 15, 01, 09, 02, 03, 12, 05, 04, 22, 06, 23, 24, 25, 26, 27, 08, 29, 30, 16

- [x] Trips: create, edit, delete (trip settings, confirm dialog)
- [x] Wishlist, add objective, ★ interest, filters, empty state
- [x] Boulder detail with local beta (photos, notes, video files from the phone)
- [x] Day planner: days, rest days, notes, drag and drop + tap to add, unplanned tray
- [x] Gear board, add gear, claims
- [x] Logging (Attempt / Sent / Flash + Undo toast), trip log, personal logbook, "Log a send" outside a trip
- [x] Recap stats
- [x] Settings: grade display, theme, Wi-Fi only
- [x] Status pill shows "On this phone"

## Phase 2 · Accounts and sharing

Screens: 13, 14, 07, 31, 10, 17, 19

- [x] Sign in with Apple, Google, email. Account prompt only on share actions. Upload local data on sign-up
  - Still open before the iOS release: Sign in with Apple (paid Apple developer account) and Google on iOS (SDK added in Xcode)
- [x] Choose and set up the sync engine. Outbox and status pill states
- [x] Invite link (copy, share, reset), deep links, join flow, invite expired
- [x] Crew list, climber sheet (make organiser, remove), leave trip
- [x] Conflict rules from tech spec §3, including the sync-conflict sheet
- [x] Account deletion, sign out

## Phase 3 · Offline pack and media

Screens: 11, 18, 20, 21

- [x] Media upload queue (compression, Wi-Fi only, retry)
- [x] Save offline per trip: background download, progress, pause, resume, storage full
- [x] YouTube links (online only), media viewer
- [x] Crew offline status per climber

## Phase 4 · Recap sharing

Screens: 28

- [x] Share card image + phone share menu, Save image, public recap link (account needed)

## Phase 5 · Polish and release

- [x] Accessibility pass (labels, dynamic type, contrast in sunlight), French strings
- [x] Privacy policy, terms, data export, store listings
  - iOS screenshots wait for a Mac (`tools/screenshots.md`)
- [ ] Secure the name: domains, store names, trademark (see D13)
- [ ] Release build: upload key, signed AAB, R8 rules, the Play App Signing SHA-1 added to the Android OAuth client for Google sign-in
  - Signing and R8 are set up and the R8 build was tried on the emulator; making the key, the first upload and the SHA-1s are README → Release build

### Fill before release

The whole path to both stores, accounts included, is [08-publishing.md](08-publishing.md).

- Every `XXX` in `site/*.md` and `site/fr/*.md` (last-updated date, who is responsible, contact) and in `fastlane/store-forms.md`
- When cragpack.app is secured, move the pages there and change `SITE` in `domain/invite/InviteLink.kt`, along with the invite links
- GitHub → Settings → Pages → Source: *GitHub Actions* (`.github/workflows/pages.yml` publishes `site/`)

## Design gaps to fill during the build

Each of these is small and should follow the existing components. Ask the product owner, or draw them in the design file, before building.

| Gap | Notes |
|---|---|
| Log a send (outside a trip) form | Opened from My logbook. Likely: name, style, grade picker, crag, date, Attempt / Sent / Flash. Reuse Add objective's pieces |
| Settings without an account | Account row reads "Create account" and opens the account prompt |
| Sign in to an existing account | "I have an account" on Create account. Email + password, plus Apple and Google |
| Edit or delete an objective | The ⋮ menu on boulder detail → sheet with Edit and Delete (danger) |
| Storage management | "Storage" in Settings: offline size per trip with "Remove offline copy" |
| Account created / data moved | Short confirmation after local trips upload to a new account |
| Notifications | Not designed. Out of v1 unless the product owner says otherwise |

## Out of scope for v1 (decided)

- Map view (location pins are stored for later)
- Importing crag and route data (manual entry only)
- Weather and rest-day suggestions
- Public or social layer beyond private trips
