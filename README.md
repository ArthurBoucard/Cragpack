# Cragpack

Collaborative, local-first trip planner for climbers. Kotlin Multiplatform + Compose Multiplatform, Android and iOS.

The product spec is in [docs/](docs/) (start with [docs/00-handoff.md](docs/00-handoff.md)); the design reference is in [design/](design/).

## Setup

**Android (Windows, macOS or Linux)**
1. Install [Android Studio](https://developer.android.com/studio) (it brings the JDK and Android SDK) and the *Kotlin Multiplatform* plugin.
2. Open this folder and let Gradle sync.
3. Run the `androidApp` configuration on an emulator or phone.

**iOS (needs a Mac)**
1. Install Xcode, a JDK 21, and `brew install xcodegen`.
2. `cd iosApp && xcodegen` creates `iosApp.xcodeproj` (generated, not committed).
3. Open it in Xcode, set your signing team, run. Xcode builds the Kotlin framework itself.

Without a Mac, CI's `ios` job builds the iOS app on every push.

**Checks:** `./gradlew :designsystem:testAndroidHostTest :shared:testAndroidHostTest :shared:compileTestKotlinIosSimulatorArm64 :androidApp:assembleDebug` (the iOS task compiles, but does not run, the iOS code on any OS)

## Structure

```
androidApp/     Android shell: MainActivity only
iosApp/         iOS shell: XcodeGen spec + one Swift file
designsystem/   tokens (generated), fonts, Lucide icons, Ct* components
shared/         the app: domain, data, features, App() root
supabase/       server tables, access rules and functions (SQL), and check.mjs that tests them
design/         handoff reference: screens, tokens JSON, grades JSON, icon SVGs
docs/           handoff spec: brief, decisions, screens, data model, tech spec, build plan
site/           privacy policy and terms (en + fr/), published to GitHub Pages by .github/workflows/pages.yml
fastlane/       store listing text and screenshots (fastlane layout), store-forms.md for the console answers
tools/          lucide-to-vector.mjs (SVG icons -> Compose vectors + LucideIcon enum),
                demo-trip.py + screenshots.md (store screenshots), app-icon.mjs (the app icon)
```

Inside `shared/src/commonMain/kotlin/app/cragpack/`:

```
domain/      pure Kotlin: entities and rules (grades, trip timing, formatting). No framework imports.
data/        AppGraph (wiring), repositories over SQLDelight, Supabase client, sync (SyncTables.kt lists what syncs)
feature/x/   one file per screen: its ViewModel and UI state at the top, the composables below
```

The schema lives in `shared/src/commonMain/sqldelight/`. Until the first release there are no migrations:
after a schema change, clear the app's data (or reinstall).

Supabase keys go in `local.properties` (never committed): `supabase.url=…` and `supabase.key=…` (publishable key only).
CI's APK gets them from the repository secrets `SUPABASE_URL`, `SUPABASE_KEY` and `GOOGLE_WEB_CLIENT_ID` (Settings → Secrets and variables → Actions); without them it stays on the phone.
Without them the app builds and runs on this phone only (no accounts).

**Supabase setup:** run each `supabase/NNN_*.sql` file, in order, in the dashboard's SQL editor (re-running one is safe).
Before changing them, check them locally: `npm i --no-save @electric-sql/pglite && node supabase/check.mjs`.
A synced table changes in three places: its `.sq` file, `SyncTables.kt` and the SQL.

**Clean-up (daily):** `supabase/functions/purge-media` removes beta files a week after their trip ends, files
nothing uses any more, and the public recap images of deleted trips, and blanks what was deleted 30 days ago (`008_purge.sql`). Deploy it once: Dashboard → Edge Functions → Deploy a new function → Via editor, name it
`purge-media`, paste `index.ts`, deploy (or `npx supabase functions deploy purge-media`). Then Integrations → Cron →
Create job: schedule `0 3 * * *`, type *Supabase Edge Function*, `POST` to `purge-media`, keeping the Authorization
header the form adds. Check a run under the job's history: it answers `{"blanked":n,"removed":n,"recaps":n}`.
After a change to `index.ts`, deploy it again the same way.

**Google sign-in (Android):** in Google Cloud Console → APIs & Services → Credentials, create two OAuth clients:
a *Web application* one, and an *Android* one for package `app.cragpack` with the debug keystore's SHA-1
`09:4E:75:34:27:9E:6B:3A:F8:BB:29:55:8A:8E:5F:C7:80:23:F8:D9` (add the release key's later).
In Supabase → Authentication → Providers → Google, turn it on and paste the Web client's id and secret.
Then put the Web client id in `local.properties` as `google.webClientId=…`; without it there's no Google button.
Sign in with Apple and Google on iOS come later (a paid Apple developer account, and the SDKs added in Xcode).

## Rules

- **Dependencies point inward:** `feature -> domain <- data`. Screens read the local database only, never the network. Exceptions: YouTube preview images, which are online only like the videos themselves (D9), and the actions that only work with the server: signing in or up, invite links (get, reset, preview, join), crew changes (make organiser, remove, leave) and Delete account. Those show a loading and a "can't right now" state.
- **Only design-system pieces in screens.** Need a new colour, size or text style? Add it to `design/tokens/cragpack.tokens.json` first; `:designsystem:generateTokens` turns it into Kotlin on build.
- **Text lives in string resources:** `shared/src/commonMain/composeResources/values/strings.xml` (and designsystem's own, for what a component says itself), French in `values-fr/`. Add a string to both. Screens use `stringResource`/`pluralStringResource`; code outside composition (ViewModels, toasts) uses `text(…)` from `feature/Text.kt`, which follows the in-app Language setting. Dates and sizes get their words from `FormatNames` (`domain/format/Dates.kt`). A new language also goes in `androidApp/src/main/res/xml/locales_config.xml` and `CFBundleLocalizations` in `iosApp/project.yml`.
- **Grades come from `design/data/grades.json`** via the generated `GradeTable`. Never hard-code a grade list.
- **New icon:** drop the Lucide SVG in `design/icons/svg/`, run `node tools/lucide-to-vector.mjs`.
- **Platform code** (`androidMain`/`iosMain`) only for what common code can't do: background downloads, share sheet, video compression.
- **Logic gets a test in `commonTest`**; it runs on the JVM and on iOS.
- Modules stay few. Split a feature into its own module when build time or team size calls for it, not before.

## Versions

Pinned in [gradle/libs.versions.toml](gradle/libs.versions.toml): Kotlin 2.4.21, Compose Multiplatform 1.12.2, AGP 9.5.0, Gradle 9.8.2.
