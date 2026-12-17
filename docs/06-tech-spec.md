# 06 · Technical spec (starting point)

Items marked **[decide]** are open choices for the developer and product owner. Everything else follows from the product decisions (`02-decisions.md`).

## 1. App architecture

- **Kotlin Multiplatform** (D5). Shared module holds:
  - the domain model and use cases
  - the local database
  - the sync client
  - the grade translator
  - formatting
- **UI [decide]:** Compose Multiplatform for both platforms (the design system maps cleanly; see `04-design-system.md`) or native SwiftUI on iOS. Recommendation: Compose Multiplatform, so the component library is written once.
- **Local database:** SQLite through SQLDelight or Room (KMP). Every screen reads from the local database, never directly from the network.
- **Networking:** Ktor client.
- **Theme:** generate Kotlin constants from `tokens/cragpack.tokens.json` (a small script or Gradle task) so tokens never drift from the design.

## 2. Local first and accounts (D3, D4)

- On first launch the app creates a **local user** (`authProvider = local`). Everything works offline and without an account.
- **Account prompt** (screen 13) is shown only before these actions:
  - invite (Crew +, Copy, Share)
  - join (open or paste an invite link)
  - Copy link on the share card
  - turning on sync across devices
- Saving the recap image works without an account.
- **Sign-in methods:** Sign in with Apple, Google, email + password. Use the official Apple and Google buttons and SDKs, following their brand rules.
- **After sign-up:** the local user's id is replaced by the account's id in every row (Supabase picks the account id, and row-level security checks it), all local data is uploaded, then the action that triggered the prompt continues (for example, show the invite link). (decided 2026-11-20)
- Signing in to an *existing* account while the phone has local trips takes the same path: the trips merge into the account (ids are UUIDs, so nothing collides). (decided 2026-11-20)
- **Email confirmation** stays on: sign-up shows "Check your email"; after tapping the link the person comes back and the app signs in with what they just typed. (decided 2026-11-20)
- **Sign out** clears the phone and starts a fresh local user; device preferences stay. Signing in again brings the trips back. (decided 2026-11-20)
- **Account deletion** inside the app (Settings → Delete account). Apple requires this for apps that let people create accounts, and Google Play has a similar rule.
- When you offer Google sign-in on iOS, Apple's review rules expect a privacy-focused login option too; Sign in with Apple covers this. Check the current App Store guidelines before submitting.

## 3. Sync and conflicts (D6)

- **Sync engine (decided 2026-11-18):** Supabase with our own sync, built in Phase 2. Phase 1 is local only (SQLDelight).
  - Push: local writes go into an outbox and are sent to Supabase when online.
  - Pull: per trip, fetch rows changed since the last cursor (server-assigned `updated_at`, small overlap window, idempotent upserts).
  - Row-level security: a member sees only their trips.
  - Revisit PowerSync if the sync code gets hairy: missed updates, membership changes, or a few hundred lines of sync logic.
- Writes go to the local database first and then into an outbox. Sync runs when online, signed in and the trip is shared.
- Use server-assigned order (or hybrid logical clocks) to decide "last" in last-write-wins.

| Data | Rule |
|---|---|
| Text fields (trip name, notes, objective name, grade) | Last write wins, field by field |
| Interest ★, crew membership | Add and remove operations. Never a conflict |
| PlanItem (objective → day) | If two people moved the same objective to **different days** while offline: the first change to reach the server wins, and the other person sees the **Sync conflict sheet (19)** to keep theirs or accept. Reorders within a day are last write wins (fractional `orderKey`) |
| Gear claims | Add and remove per user, never a conflict. Claims may exceed the quantity needed: people can bring extra (decided 2026-11-18) |
| LogEntry | Append-only per user. No conflicts. Undo = soft delete |
| Deletes | Soft delete (tombstones). A deleted trip disappears for everyone, but each user's LogEntries keep their snapshot (D2) |

- The status pill reflects the outbox: `N edits to sync` while there are pending changes, `Synced` when empty, `On this phone` without an account.

## 4. Offline pack and media (D9)

- **Save offline** downloads every beta media file (videos, photos, topos) of one trip; its data is always on the phone. It's a switch per trip on this phone (`trip_offline`), on by default when joining.
  - It runs in the same transfer worker as uploads (Android WorkManager; iOS only while the app is open for now, a background URLSession later).
  - It resumes after interruption: whatever isn't on the phone yet is simply fetched on the next run; a failed download tries again a minute later.
  - It shows the states from screens 11 and 18: saving %, queued, saved, and held because storage is full, Wi-Fi only is on, or the user paused it. The pill inside the trip says Saving N%, Paused or N/M saved.
  - Each phone reports how much of the trip it holds (`member_offline`, one row per climber, the last phone wins), and why it isn't all of it (`state`: saving, paused, or partial when days were removed), so Crew (07) and the climber sheet (31) show Saved, Saving N%, Paused, Partly saved or Not saved. Holding nothing reads as Not saved.
  - Free space is checked against what's left, keeping 200 MB free. When the phone is full it shows **Free up** and **Retry all**, and carries on by itself once there's room.
- **Uploads:** files are compressed when picked: photos to 2048 px at JPEG 80, topos to 3072 px at 85 (EXIF dropped), video to 720p H.264 at about 1.4 Mbps, at most 2 minutes. The file goes up first; its `media` row syncs once Storage has it, so crewmates never see a row whose file is missing. With **Wi-Fi only** on, uploads and downloads wait ("Needs Wi-Fi"). A failed upload retries after 30 s, 1, 2 and 4 minutes, then shows "n uploads failed · Retry" on the boulder. Android runs transfers in WorkManager; iOS only while the app is open for now.
- **Settings → Storage** lists the beta files on this phone per trip and day ("Not planned" for objectives on no day). Removing a day or a whole trip deletes only files that are on the server; mine still waiting to upload stay. A removed day stays off the offline copy until Download is tapped again. It asks first only when the files can't come back (deleted on the server, or past `betaKeptUntil`). At each launch the app deletes files nothing uses any more (a deleted beta, a trip left, an abandoned cover, everything after signing out).
- **Downloads:** trip covers download on their own. A beta tile whose file isn't on the phone shows "Tap to download"; Save offline fetches them all.
- **YouTube:** store the URL only. Play with YouTube's official embedded player or open the YouTube app. Never download. Always marked "online only".
- **Storage (decided 2026-12-13):** a private Supabase Storage bucket `media`, path `{trip_id}/{media_id}.jpg|mp4`, read and written by trip members only (supabase/006_media.sql). Free tier: no per-trip quota, 25 MB per file.
- **Retention (decided 2026-12-13):** beta photos and videos stay on the server until a week after the trip's end date (`Trip.betaKeptUntil`); a daily Edge Function (`purge-media`, README) deletes them after that, and files nothing uses. Covers, notes, YouTube links and all trip data stay. The trip overview warns during that last week, the Add beta sheet says until when, and after it the app refuses new files. Saved-offline copies on phones are not touched.

## 5. Invite links

- Format `https://cragpack.app/j/<token>` (**[decide]** the domain is not secured yet; see D13), opened as Universal Links (iOS) and App Links (Android).
- If the app isn't installed, the link opens a small web page with the store links.
- Opening a link signed out → Join (10) → account prompt (13) → join → Saving offline (11).
- **Reset** in Trip settings revokes the token. Old links show **Invite expired (17)**.
- **[decide]** whether links expire by default, and whether only organisers can reset links and remove climbers (the design assumes organisers can).

## 6. Grades (D7, D8)

- Store `scale + value` exactly as entered.
- `band` and `sortIndex` come from `data/grades.json`. Keep that table in the shared module as the single source.
- The display settings (boulders: As entered / Font / V; routes: As entered / French / YDS) only change how grades are shown, never what is stored. Convert Font ↔ V and French ↔ YDS with the table; a grade never converts across disciplines.
- Filters and the pyramid group by band within one discipline, so mixed scales sort correctly and a 6A boulder never shares a row with a 6a route. Where a list mixes both (recap, logbook "All"), the pyramid and hardest grade cover the discipline with more sends; the recap shows a Boulders / Routes switch.

## 7. Recap share image

- Render the share card (screen 28) to an image on the device, for example 1080×1350, and hand it to the phone's share menu.
- "Copy link" creates a read-only public recap link and needs an account.
- **Built (decided 2026-12-14):**
  - The preview is the image: the card is laid out at 360×450 with density 3, so it is a 1080×1350 PNG on every phone. It keeps Sunlight colours in both themes. Photo: the trip cover, else its contour pattern; no picker. At most 3 pyramid rows (lower bands fold into "≤5+").
  - Save image: Android 10+ saves to Pictures/Cragpack without a permission; Android 8–9 opens the share menu instead; iOS asks for add-only Photos access.
  - The link is a frozen snapshot of the card, nothing more: one per trip, made by any member; each Copy link uploads the current card under it. Until the domain is ours it is the image's public Storage URL (`…/storage/v1/object/public/recap/<token>.png`); later `cragpack.app/r/<token>`, a page with the image as `og:image` (an Edge Function can't serve HTML on the supabase.co domain).
  - Links don't expire and can't be removed on their own; deleting the trip removes the image within a day (purge-media).

## 8. Platform details

- **Safe areas:** use OS insets for the status bar and home indicator. Lists get bottom padding so the last item clears the dock.
- **Theme:** Auto follows the system setting; the user can force Dark or Sunlight in Settings.
- **Accessibility:**
  - every icon-only button has a label (the mock's `aria-label` text is the wording to use)
  - support dynamic text size
  - keep text at 13 pt or more and tap targets at 44 pt or more
- **Localisation:** English and French (Compose string resources). The language follows the phone; Settings → Language overrides it (Auto / English / Français). Check that the five dock tabs fit.

## 9. Privacy and legal (EU)

- Privacy policy and terms (linked from the account prompt).
- A way to export and delete personal data (GDPR).
- Location pins are stored only on objectives the user creates; there's no background location.
- Guidebook scans are shared only inside a private trip. A future public layer would need a copyright review.
