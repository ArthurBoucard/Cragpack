# Store forms

Answers for the console forms that aren't text files, matching the [privacy policy](../site/privacy.md). Fill them in when the store accounts exist. If the app starts collecting something new, change the policy and these answers together.

Listing text is in `metadata/android/<locale>/` (Google Play) and `metadata/<locale>/` (App Store), in fastlane's layout. Screenshots: [tools/screenshots.md](../tools/screenshots.md).

## Both stores

| Field | Answer |
|---|---|
| Category | Sports |
| Price | XXX |
| Contact email | XXX (same as the privacy policy) |
| Privacy policy | https://arthurboucard.github.io/Cragpack/privacy (fr: …/fr/privacy). Moves to cragpack.app later |
| Terms | https://arthurboucard.github.io/Cragpack/terms |
| Ads | None |
| Age | 13+. Not aimed at children |
| Review account | Reviewers need an account to see invites and sync: create one (XXX) with a trip in it, and give its email and password in the review notes |

## Google Play: Data safety

- **Does the app collect or share user data?** Yes, it collects data. Nothing is shared: Supabase processes it for us, and Play doesn't count service providers as sharing.
- **Encrypted in transit:** Yes (HTTPS only).
- **Users can ask for their data to be deleted:** Yes, with Settings → Delete account in the app. Play also asks for a web link for deletion requests: the privacy policy's "Your rights" section (contact XXX).
- **Account creation:** optional. Without one, nothing leaves the phone. So every item below is "optional" (the user chooses to create an account).

| Data type | Collected | Why | Notes |
|---|---|---|---|
| Personal info → Email address | Yes | Account management | |
| Personal info → Name | Yes | App functionality | The name the crew sees |
| Personal info → User IDs | Yes | Account management | Supabase user id |
| Photos and videos → Photos, Videos | Yes | App functionality | Beta media and trip covers. Beta media is deleted a week after the trip ends |
| App activity → Other user-generated content | Yes | App functionality | Trips, projects, plans, gear, notes, logbook |
| Location | No | | A project's pin is the boulder's position, typed in by the user; the app has no location permission. Declare "Approximate location" only if Play review disagrees |
| App info and performance (crash logs, diagnostics) | No | | No crash reporting or analytics |
| Device or other IDs | No | | |

Processed ephemerally: No. Required for the app to work: No (optional, see above).

**Content rating (IARC):** no violence, sex, drugs, gambling or bad language. "Users can interact or exchange content": Yes, but only within a trip's crew, who join by an invite link; there is no public content or chat. "Shares location": No. "Digital purchases": No.

**Target audience:** 13 and over (13–15, 16–17, 18+). Not designed for children, so the Families policy doesn't apply.

## App Store: App Privacy

**Tracking:** No. The app doesn't track users across other companies' apps or websites.

Data linked to the user (all for **App Functionality** only; none used for tracking, advertising or analytics):

| Category | Type |
|---|---|
| Contact Info | Email Address, Name |
| User Content | Photos or Videos, Other User Content |
| Identifiers | User ID |

Not collected: Location (see Play's note above), Usage Data, Diagnostics, Purchases, Financial Info, Health, Contacts, Browsing or Search History, Sensitive Info.

**Account deletion:** in the app (Settings → Delete account), which Apple requires for apps with accounts.

**Sign in with Apple:** Apple's guideline 4.8 requires it, or an equivalent, if the iOS app offers Google sign-in. Still open (Phase 4 carry-over); decide before submitting.

**Age rating:** from Apple's questionnaire: no objectionable content; user content is shared only within a crew that joins by invite, with no public content or chat. The 13+ minimum for accounts is in the terms, whatever rating comes out.

**Export compliance:** the app uses only standard HTTPS, so it qualifies for the exemption; `ITSAppUsesNonExemptEncryption` is NO in iosApp/project.yml.
