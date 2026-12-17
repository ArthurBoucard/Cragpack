# Publishing Cragpack on Google Play and the App Store

Every step from creating the accounts to the app being live, in the order to do them. Rules checked in December 2026; stores change them often, so trust what the consoles say over this page when they differ.
Repo files it relies on: `fastlane/` (listing text, screenshots, `store-forms.md` with the console answers), `site/` (privacy policy and terms), README → *Supabase setup*, *Google sign-in*, *Release build*.

## What it costs and how long it takes

| | Cost | Wait |
|---|---|---|
| Google Play developer account | US$25, once | Identity check: days; an organization account up to a few weeks |
| D-U-N-S number (only for a Google organization account) | Free | About 5 working days |
| Apple Developer Program | US$99 a year (about €99 at checkout) | Usually 24–48 h |
| Domain `cragpack.app` | About €15–20 a year | Minutes |
| Supabase | Free, or US$25/month for Pro (see 0.4) | – |
| Email sending for sign-up (Brevo, Resend…) | Free tier is enough to start | An hour to set up |
| Building iOS without a Mac | GitHub Actions minutes, or a rented Mac for a day | – |
| Store reviews | – | Google: up to 7 days the first time; Apple: usually 1–2 days |

Realistic total: **3 to 5 weeks** from today to both stores, mostly waiting (D-U-N-S, Google's 14-day test if it applies, reviews). Start the account steps (Part A1–A3, B1–B2) now: they run in parallel with the rest.

---

## Part 0 · Before either store

### 0.1 Secure the name (D13)
1. **Trademark:** search "Cragpack" on [INPI data](https://data.inpi.fr) and [EUIPO eSearch](https://euipo.europa.eu/eSearch/) in classes 9 (software) and 42 (online services). Registering it yourself at INPI costs about €190 for one class; optional, but it's what lets you claim the name later.
2. **Domain:** buy `cragpack.app` (any registrar: OVHcloud, Gandi, Cloudflare).
3. **Stores:** search "Cragpack" on both stores.
4. **Bundle ID:** `app.cragpack` (Android `applicationId`, iOS `PRODUCT_BUNDLE_IDENTIFIER`) can never change after the first upload. It's right once you own `cragpack.app`. If you take another name, change both before step A8 / B5, and the ponytail comments that mark them.
5. Then move the site to the domain and change `SITE` in `domain/invite/InviteLink.kt` (docs/07, *Fill before release*).

### 0.2 Who publishes: you, as your EI
You are an *entrepreneur individuel* (micro-entreprise). For the stores:
- **Apple:** a sole proprietorship enrolls as an **individual**. Your legal first and last name show under the app's name. No D-U-N-S.
- **Google:** two choices, see A2. Either way the legal name is yours (an EI has no separate legal person).
- **The EU's Digital Services Act (DSA):** both stores ask whether you are a *trader* (acting for a business). Publishing under your registered business means **yes**. Then your **address, phone number and email are shown publicly** on the listing (Apple: EU storefronts; Google: everywhere, from March 2027). If your micro-entreprise is registered at home and you don't want that address public, take a *domiciliation* address (about €10–30 a month) and move your business address there **before** asking for the D-U-N-S, since every record must match. If you're unsure about trader status, the stores' own help says to ask a legal professional.

### 0.3 Fill every `XXX`
`site/privacy.md`, `site/terms.md`, `site/fr/*.md` and `fastlane/store-forms.md`:
- **Who is responsible:** your legal name + "EI", your SIRET, your business address.
- **Contact:** an email you'll read (a dedicated one, e.g. `contact@cragpack.app` once you have the domain).
- **Last updated:** the date you publish.
- **Mentions légales:** in France a professional's website must show its publisher (name, EI, SIRET, address, email or phone) and its host (*hébergeur*: GitHub, Inc., 88 Colin P. Kelly Jr. St, San Francisco, CA 94107, USA). Add a short section to `site/index.md` (and `site/fr/index.md`).
- `store-forms.md`: price (Free), contact email, the review account (0.6).

### 0.4 The server, ready for strangers
1. **Run the SQL:** Supabase → SQL editor → run each `supabase/NNN_*.sql` in order, including the new `008_purge.sql`. Re-running the old ones is safe.
2. **Clean-up job:** deploy `supabase/functions/purge-media` again (its `index.ts` changed) and check its daily cron job (README → *Clean-up*). A run answers `{"blanked":n,"removed":n,"recaps":n}`.
3. **Email (required):** Supabase's built-in email only delivers to your own team's addresses. Without your own SMTP, nobody else gets the sign-up confirmation and they can't create an account. Make a [Brevo](https://www.brevo.com) (French, 300 emails/day free) or Resend account, verify your domain there, then Supabase → Authentication → Emails → SMTP settings: paste host, port, user, password, sender `Cragpack <hello@cragpack.app>`. Send yourself a sign-up to check.
4. **Auth URLs:** Authentication → URL configuration: Site URL = your site (where the confirmation link lands).
5. **Plan:** a free project pauses after about a week with little activity, and has no backups to restore. Once real people rely on it, **Pro (US$25/month)** removes pausing and adds daily backups. Your choice; start free if you like, but upgrade before you advertise the app.
6. **Google sign-in for everyone:** Google Cloud Console → *Google Auth Platform* (OAuth consent screen) → Audience → **Publish app** ("In production"). While it says "Testing", only the test users you listed can sign in with Google. The basic scopes Cragpack asks for (email, profile) need no Google verification.

### 0.5 The website live
1. Merge the open branches into `main` (`phase-5`, then `release-prep`).
2. GitHub → Settings → Pages → Source: **GitHub Actions**. `pages.yml` then publishes `site/`. (Pages on a private repository needs a paid GitHub plan; on a public one it's free.)
3. Open the privacy policy and terms URLs in a browser. Both stores need them public: privacy policy URL, account-deletion page (the policy's "Your rights" section), support URL (the site's home page).

### 0.6 An account for the reviewers
Both stores' reviewers sign in. Make a real account in the app (e.g. `review@cragpack.app`) with a trip, a few projects, a beta photo and a logged climb, and a second account in that trip so the crew shows. Write the email and password in `store-forms.md` (it's only for you; don't commit the password, keep it in your password manager) and give them in each console (A6, B8).

---

## Part A · Google Play

### A1 · A Google account for publishing
Make a Google account just for the business (it owns the Play Console), turn on 2-Step Verification, and add a recovery phone and email. Keep the Android phone you'll test on signed in to it, or to a tester account.

### A2 · Choose the account type (can't be changed easily later)
| | **Personal** | **Organization** |
|---|---|---|
| Needs | Your ID | Your EI's D-U-N-S number, your ID, business documents (*avis de situation SIRENE* or RNE extract), a business phone and email |
| Before production | **A closed test with at least 12 testers opted in for 14 days in a row**, then an application for production access (accounts created after 13 Nov 2023) | No such test |
| Shown on the store | Your name | Your EI's name (your legal name) |

**Recommendation:** if you can line up 12 people with Android phones (your climbing partners) for two weeks, **Personal** is simpler and sure to be accepted. If not, go **Organization**: ask for the D-U-N-S first (A3), which adds about a week but removes the 14-day test. Organization verification for a one-person business can take longer and Google may ask questions; answer with your SIRENE documents.

### A3 · (Organization only) Get the D-U-N-S number
1. Look up your business on Apple's free [D-U-N-S lookup](https://developer.apple.com/enroll/duns-lookup/): Dun & Bradstreet often already has one for registered French businesses. If not, request it there, free (about 5 working days). Never pay a site for it.
2. Use **exactly** the name and address of your SIRENE record (*avis de situation*), letter for letter. Google rejects a mismatch between the D-U-N-S record and your payments profile.

### A4 · Create the developer account
1. Go to [play.google.com/console/signup](https://play.google.com/console/signup), signed in with the A1 account.
2. Choose the type from A2. Pay US$25 with a card.
3. **Developer name:** what the store shows under the app, e.g. "Cragpack".
4. Fill in the legal name, address, phone and contact email (they must match your ID or D-U-N-S record). Verify the email and phone when asked.
5. **Identity:** upload your ID when Play Console asks. Google may also ask you to confirm you own an Android phone, through the Play Console app.
6. **Trader status (DSA):** Account details → declare it (0.2), with the contact details to show.
7. No merchant account: Cragpack is free.
8. Wait for "verified" on the Play Console home page. Since 2026 every app installed on certified Android phones must come from a verified developer; a verified Play account counts, and Play registers your apps for you.

### A5 · Create the app
Play Console → **Create app**:
- App name: `Cragpack: Climbing Trips` (`fastlane/metadata/android/en-US/title.txt`)
- Default language: English (United States) – en-US
- App or game: **App**. Free or paid: **Free** (a free app can never become paid later).
- Accept the declarations (Developer Program Policies, US export laws).

### A6 · App content (Policy and programs → App content)
Answer every item; most answers are in `fastlane/store-forms.md`.
- **Privacy policy:** the site's privacy URL.
- **App access:** "All or some functionality is restricted" → add the review account (0.6) with a line of instructions ("Sign in with this email; open the trip X").
- **Ads:** No.
- **Content rating:** the IARC questionnaire, answered in `store-forms.md` (users exchange content, but only within an invite-only crew; no location sharing, no purchases).
- **Target audience:** 13 and over, not designed for children (`store-forms.md`).
- **Data safety:** copy `store-forms.md` section by section, including the account-deletion web link.
- **Government, financial, health, news apps:** No to each.
- **Advertising ID:** the app doesn't use it: "No".
- **Trader status** for this app (A4 step 6).

### A7 · Store listing (Grow users → Store presence → Main store listing)
- Short and full description: `fastlane/metadata/android/en-US/short_description.txt` and `full_description.txt`.
- **App icon:** `fastlane/metadata/android/en-US/images/icon.png` (512 × 512).
- **Feature graphic: 1024 × 500, required.** Not made yet: ask me and I'll draw one from the icon.
- **Phone screenshots:** the five in `fastlane/metadata/android/en-US/images/phoneScreenshots/`.
- Category: **Sports** (or Travel & Local). Contact email: the one from 0.3. Website: the site.
- **Translations → Add → French (France):** the `fr-FR` folder's text and screenshots.
- Store settings: tags, and the contact details again.

### A8 · Build the release
Follow README → *Release build*, steps 1–3: make the upload key once (back it up with its passwords: losing it means asking Google to reset it), add its four lines to `local.properties`, raise `versionCode`, then:
```
./gradlew :androidApp:bundleRelease
```
The file to upload is `androidApp/build/outputs/bundle/release/androidApp-release.aab`.

### A9 · Internal test first (minutes, no review)
1. Test and release → Testing → **Internal testing** → Create release. Accept **Play App Signing** (Google keeps the key that signs what users install; your upload key only proves uploads come from you).
2. Upload the `.aab`, name the release `0.1.0 (1)`, save, roll out.
3. Testers tab: add your own Google account (and a few friends'), copy the opt-in link, open it on your phone and install from Play.
4. **Google sign-in:** add the two Android OAuth clients from README → *Release build*, step 5 (SHA-1 of Play's app signing key, from Test and release → App integrity → App signing; and of your upload key). Then try Google sign-in in the Play-installed app. Without this, it fails in every Play build.
5. Check App bundle explorer for warnings (16 KB memory page support, target API level). There should be none: the app targets API 36.

### A10 · Closed test (required for a Personal account)
1. Testing → **Closed testing** → create a track, add the same `.aab` (or a newer one).
2. Testers: an email list or a Google Group with at least **12 people** (more is safer: anyone who opts out before 14 days stops counting). Send them the opt-in link; they must install it from Play and keep it.
3. Ask them to really use it: plan a trip together, log climbs, add beta. Google looks at engagement, and you'll fix real bugs.
4. After **14 days in a row** with 12+ opted in: Dashboard → **Apply for production**. You answer questions about the test (who tested, what you changed, why it's ready). Review: up to 7 days.

Organization account: the closed test is optional, but do a short one anyway.

### A11 · Production
1. Test and release → **Production** → Countries/regions: all, or start with France and the EU.
2. Create release → add the tested `.aab` from the library → release notes in English and French → Save → **Send for review**. Optional: Publishing overview → Managed publishing, to choose the moment it goes live after approval.
3. Use a staged rollout (e.g. 20 %) for the first release, then go to 100 % once Android vitals show no crashes.
4. The first review takes from a few hours to about 7 days. Answer any policy email quickly.

---

## Part B · App Store

### B0 · What the repo still needs for iOS (I can do these)
The Android side is ready. iOS isn't yet:
1. **Privacy manifest** (`PrivacyInfo.xcprivacy`): Apple refuses uploads that use "required reason" APIs without declaring them (error ITMS-91053). Cragpack uses `NSUserDefaults` (the language setting), and Compose Multiplatform uses file-timestamp and system-boot-time APIs. Because the shared framework is static, the app itself must carry the manifest.
2. **A release job that signs and uploads from GitHub Actions**, since you have no Mac (B5).
3. **iOS screenshots** at 6.9" (1320 × 2868), taken in the CI's simulator or on a rented Mac.
4. **iPhone only?** Unless `TARGETED_DEVICE_FAMILY` says iPhone, the App Store also asks for iPad screenshots. Setting it to iPhone avoids that (iPads still run the iPhone app).
5. Sign in with Apple only becomes required if Google sign-in is added on iOS (App Review guideline 4.8). Today iOS has email sign-in only, so it's not needed.

### B1 · An Apple Account
Create one at [account.apple.com](https://account.apple.com) with your legal name, turn on two-factor authentication (needs a trusted phone number; an iPhone helps but isn't required).

### B2 · Enroll in the Apple Developer Program
1. [developer.apple.com/programs/enroll](https://developer.apple.com/programs/enroll/) (or the Apple Developer app on an iPhone/iPad, which is quicker).
2. Entity type: **Individual / Sole proprietor**. Legal name exactly as on your ID; no company name, no nickname.
3. Verify your identity with your ID card or passport, pay about €99 (yearly; it renews unless you cancel, and your apps leave the store if it lapses).
4. Confirmation usually within 48 h.

### B3 · Agreements and the DSA
In [App Store Connect](https://appstoreconnect.apple.com) → Business:
- Accept the **Apple Developer Program License Agreement** (enough for a free app; no banking or tax forms).
- **Digital Services Act:** declare you're a trader (0.2) and give the address, phone and email to show. Apple verifies it, which can take days; **until it's verified the app is not on any EU storefront**, so do this first.

### B4 · Identifiers, certificate, profile and API key
All at [developer.apple.com/account](https://developer.apple.com/account), Certificates, Identifiers & Profiles:
1. **Identifiers → +:** App ID, explicit, bundle ID `app.cragpack`, description "Cragpack". No extra capability for now.
2. **Certificate (Apple Distribution)** without a Mac, with OpenSSL (Git Bash has it):
   ```
   openssl req -new -newkey rsa:2048 -nodes -keyout cragpack-dist.key -out cragpack-dist.csr -subj "/emailAddress=YOU@example.com/CN=Your Name/C=FR"
   ```
   Upload the `.csr` under Certificates → + → Apple Distribution, download `distribution.cer`, then make the `.p12` the build needs:
   ```
   openssl x509 -inform der -in distribution.cer -out distribution.pem
   openssl pkcs12 -export -legacy -inkey cragpack-dist.key -in distribution.pem -out cragpack-dist.p12
   ```
   Keep the `.key` and `.p12` and their password outside the repo (`*.p12`, like `*.jks`, must never be committed).
3. **Profiles → +:** App Store Connect distribution profile for `app.cragpack` with that certificate; download the `.mobileprovision`.
4. **App Store Connect API key:** App Store Connect → Users and Access → Integrations → App Store Connect API → generate a key with the *App Manager* role. Download the `.p8` (only once) and note the Key ID and Issuer ID.
5. Put the `.p12` (base64), its password, the profile (base64), the `.p8` and the two IDs in GitHub → Settings → Secrets → Actions, for B5.

### B5 · Build and upload without a Mac
Two ways:
- **GitHub Actions (recommended):** the `ios` CI job already builds the app on a macOS runner. A release job does the same in Release, signs it with the B4 secrets, and uploads it to App Store Connect with the API key. Ask me to write it. macOS minutes are free on a public repository; on a private one they count ten times against the free monthly minutes.
- **A rented Mac for a day** ([Scaleway](https://www.scaleway.com/en/hello-m1/) has Mac minis in Paris, billed by the hour with a 24 h minimum, per Apple's licence): install Xcode, `brew install xcodegen && xcodegen` in `iosApp/`, open the project, let Xcode manage signing with your account, Product → Archive → Distribute → App Store Connect. Handy also to take the iOS screenshots (`tools/screenshots.md`).

Each upload needs a new build number: raise `CURRENT_PROJECT_VERSION` in `iosApp/project.yml` (and `MARKETING_VERSION` for a new version). Export compliance is already answered (`ITSAppUsesNonExemptEncryption: false`).

### B6 · Create the app in App Store Connect
Apps → + → New App:
- Platform iOS. Name: `fastlane/metadata/en-US/name.txt`. Primary language: English (U.S.). Bundle ID: `app.cragpack`. SKU: anything, e.g. `cragpack-ios`. User access: full.
- App Information → add the **French** localization (name and subtitle from `fastlane/metadata/fr-FR/`).
- Category: **Sports** (secondary: Travel).
- **Age rating:** the questionnaire (Apple's 2025–2026 version, with the 13+/16+/18+ tiers and the newer descriptors). Users share photos and videos within private crews; no live location sharing (a boulder's saved coordinates aren't someone's location).
- **App Privacy:** privacy policy URL, then the data types from `store-forms.md` → Publish.

### B7 · TestFlight
1. After an upload, the build appears under TestFlight once processed (15–60 min).
2. **Internal testing:** add yourself (and anyone on your team) → install TestFlight on an iPhone → test the build, especially sign-up, an invite link, Save offline and Share. No review needed.
3. **External testing** (friends with iPhones, up to 10,000): needs a quick Beta App Review of the first build.

You need at least one real iPhone to try it on: yours or a friend's through TestFlight.

### B8 · The version page and submission
App Store → iOS App → version 0.1.0:
- **Screenshots:** iPhone 6.9" (1320 × 2868), 3 to 10 per language (B0.3).
- Promotional text, description, keywords, support URL, marketing URL (optional): `fastlane/metadata/{en-US,fr-FR}/`.
- **Build:** choose the TestFlight build.
- **App Review Information:** the review account (0.6), your phone and email, and notes, e.g.: "Cragpack plans climbing trips for a small crew. Sign in with the account above; it is in a trip with a second account. Crews are private and invite-only: photos and videos are only visible to members. Account deletion: Settings → Delete account."
- Version release: manual (you press Release after approval) for the first one.
- **Add for Review → Submit.** Most reviews take 24–48 h.

---

## Review risks worth preparing for
- **User-generated content** (Apple guideline 1.2, Google's UGC policy): crew members share photos, videos and text. Reviewers may ask for a way to report objectionable content and block a user. Crews are invite-only and an organiser can remove a climber, which usually answers it; if a reviewer insists, a "Report" action on beta items (sending an email to your contact address) is a small change.
- **Sign-up must work for the reviewer:** custom SMTP (0.4) and Google's consent screen in production (0.4), or the review fails at the first screen.
- **The account-deletion web link** (Play) must open a public page that explains how.
- **Apple guideline 4.8:** only if Google sign-in comes to iOS without Sign in with Apple.

## After launch
- **Every update:** Android `versionCode` +1 (and `versionName`); iOS `CURRENT_PROJECT_VERSION` +1 (and `MARKETING_VERSION`). Release notes in both languages.
- **Yearly deadlines:** Google raises the required target API level every August; Apple requires a newer Xcode/SDK for uploads each spring; the Apple membership renews each year.
- **Watch:** Play Console → Android vitals (crashes, ANRs); App Store Connect → TestFlight crashes and ratings; the contact inbox (privacy and deletion requests must get an answer, GDPR gives you one month).
- **Money:** the app is free, so nothing to declare to URSSAF from the stores. If you ever charge, that's a Play merchant account, Apple's Paid Apps agreement with banking and tax forms, and the stores' payouts become turnover of your micro-entreprise.

## Sources
- Google: [testing requirements for new personal accounts](https://support.google.com/googleplay/android-developer/answer/14151465?hl=en), [verify your developer identity](https://support.google.com/googleplay/android-developer/answer/10841920?hl=en), [trader status](https://support.google.com/googleplay/android-developer/answer/17594752?hl=en), [Android developer verification](https://developer.android.com/developer-verification), [D-U-N-S in a payments profile](https://support.google.com/paymentscenter/answer/13992651)
- Apple: [enrolling with the Apple Developer app](https://developer.apple.com/help/account/membership/enrolling-in-the-app/), [D-U-N-S](https://developer.apple.com/fr/support/D-U-N-S/), [DSA compliance](https://developer.apple.com/help/app-store-connect/manage-compliance-information/manage-european-union-digital-services-act-compliance-information), [age rating updates](https://developer.apple.com/news/upcoming-requirements?id=07242025a), [age ratings reference](https://developer.apple.com/help/app-store-connect/reference/age-ratings)
- Kotlin: [privacy manifest for iOS apps](https://kotlinlang.org/docs/multiplatform/multiplatform-privacy-manifest.html)
- Supabase: [custom SMTP](https://supabase.com/docs/guides/auth/auth-smtp), [project pausing](https://supabase.com/docs/guides/platform/free-project-pausing), [pricing](https://supabase.com/pricing)
- France: [D-U-N-S for a micro-entreprise (Indy)](https://www.indy.fr/guide/creation-entreprise/etapes/immatriculation/duns/)
