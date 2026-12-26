# iTeam Chat on Google Play: preparation

## What's ready in the code
- **Play build:** the workflow `android-play.yml` builds the signed `.aab` (Android App Bundle) when run with `confirm=BUNDLE`, and leaves it under the run's Artifacts.
  - **Package name:** `com.jondhale.iteam.next`. This is the same app people already installed from iteamchat.in.
  - **Signing:** the same signing key, so those users can update from Play without losing chats.
- **Updates:** the Play build never offers the website APK. "Update" buttons open the Play listing, as Play's policy requires. The website APK keeps working as before.
- **Target and minimum Android:** targetSdk 36, minSdk 28 (Android 9 and later).
- **Account deletion** inside the app: Settings → Delete my account.

## What only Devendra can do (in order)
1. **Create a Play Console developer account** at play.google.com/console.
   - There's a one-time fee of US $25.
   - Identity check: PAN or Aadhaar for a personal account. For an organisation account you need a D-U-N-S number.
   - Pay in Play Console yourself. Never paste card or UPI details anywhere else.
2. **Choose the account type:**
   - **Personal account (created after Nov 2023):** Google requires a **closed test with at least 12 testers, opted in for 14 days in a row**, before you can apply for production.
   - **Organisation account:** no 12-tester rule.
3. **Create the app:**
   - Name: **iTeam Chat**.
   - Default language: English (India).
   - App, Free.
   - Accept the declarations.
4. **Play App Signing:** choose **"Use your own upload key"** (the default flow). When asked, upload the first `.aab` from `android-play.yml`.
5. **Store listing:** use the text below.
   - App icon: 512×512.
   - Feature graphic: 1024×500.
   - At least 2 phone screenshots; 4–8 recommended.
6. **App content:** answer using the sections below.
   - Privacy policy
   - App access (a reviewer account)
   - Ads (none)
   - Content rating
   - Target audience (18+)
   - Data safety
   - Government apps (no)
   - Financial features (no)
   - Health apps form: NOT "no" — see below
7. **Testing:**
   - **Testing → Closed testing:** create a release, upload the `.aab` and add testers by email list.
   - With a personal account, keep 12+ testers opted in for 14 days.
   - Then apply for production.

## Store listing text
**Short description (80 characters max):**
Chat, tasks and team work in one private app — works with iPhone users too.

**Full description:**
iTeam Chat brings your chats, tasks and team work together in one simple app.

• Private chat and groups: end-to-end encrypted messages, photos, voice notes and files.
• Tasks that get done: assign to one person or the whole group, get acceptance, set follow-ups and reminders, and earn badges for finishing on time.
• Modules for real work: attendance, finance, CRM, society, builder, legal, clinic, tuition, rent, khata, kids, travel, events, family safety and more.
• Works with iPhone: chat and share tasks with iTeam users on iPhone and iPad.
• Hindi and Marathi, plus English.
• Rewards and themes: share iTeam with your reference code and unlock animated themes for your chat card.
• No ads. No tracking.

iTeam Chat is not a medical device and does not diagnose, treat, cure or prevent any condition. Care and gym records are for your own record keeping; ask a doctor for medical advice.

**Category:** Communication. **Tags:** chat, tasks, team, productivity.
**Contact email:** deven86@me.com. **Website:** https://iteamchat.in. **Privacy policy:** https://iteamchat.in/privacy.html

## App access (for Google's reviewers)
Sign-in uses Google or Apple, so reviewers need working steps. Two options:
- **Option A:** give a test Google account that is already set up, with its password, in the Play Console "App access" form. Never put it in chat or in GitHub.
- **Option B:** write "Sign in with any Google account; no invite is needed. To see chats, add the contact using the QR code in the screenshots."

## Content rating questionnaire
- **Category:** Communication / social.
- **Users can talk to each other:** **Yes**. Rooms are public chats with reporting, blocking and moderation.
- **Users share their location:** **Yes**, but only Nearby (rounded to about 1 km, off by default) and SOS, which goes only to chats you pick.
- **Violence, sexual content, gambling, drugs:** No.
- **Target audience:** **18 and over.** Rooms need 18+, and the app asks for a birthday.

## Data safety form
**Overall:**
- Data encrypted in transit: **Yes**.
- Users can request deletion: **Yes**, in the app (Settings → Delete my account) or by email.
- No data is sold, and none is used for ads.

| Data type | Collected? | Shared? | Purpose | Notes |
|---|---|---|---|---|
| Name | Yes | No | App functionality | Display name for contacts |
| Email address | Yes | No | Account management | From Google/Apple sign-in; stays on the device unless you share it |
| User IDs | Yes | No | App functionality | Your iTeam ID |
| Photos (profile) | Yes | No | App functionality | Optional |
| Messages (texts, photos, voice, files) | Yes | No | App functionality | End-to-end encrypted; the relay can't read them and deletes them after delivery |
| Approximate and precise location | Yes | No | App functionality | Nearby (opt-in, about 1 km), SOS, and attendance punches when the company asks for it (end-to-end encrypted) |
| Crash logs and diagnostics | Yes | No | Analytics (app stability) | Can be turned off: Settings → Send crash reports |
| Contacts, calendar, health, financial info, web history | **No** | — | — | — |

"Shared" in Google's sense means given to third parties. Apple iCloud, the iTeam relay and Firebase Cloud Messaging are service providers that only carry encrypted data, which Google does not count as sharing.

## Permissions to declare
- **Camera:** scan QR codes and take photos.
- **Microphone:** voice notes.
- **Location (approximate and precise):** Nearby, SOS and attendance punches at the office.
- **Foreground service, data sync:** saving and restoring the user's own backup while the screen is off.
- **Notifications:** messages and reminders.
- **Exact alarms:** not used.
- **"All files access":** not used.

## Before going live
- **Privacy policy:** the page on iteamchat.in must also mention the relay server, Google sign-in and crash reports. A draft is in `design/privacy-draft.html`; publish it after Devendra approves.
- **Store artwork:** make screenshots from the latest build (light and dark).

## Checked against the code, 26 Dec 2026
- Report, Block, the word filter, 18+ and the room rules were missing on Android; built before the first review.
- Health Connect is left out of the Play build. Adding it needs the Health apps declaration and a line in the privacy policy.
- `android/play/README.md` is from the time before the relay server: do not use its texts.
- **Health apps form (every app must fill it, closed testing too):** the app has Gym & Training, a food diary, Care (medicines, prescriptions) and Clinic Desk. Tick: Activity and fitness; Nutrition and weight management; Medication and treatment management; Healthcare services and management. "No health features" would be false.
- **Account type:** Google asks medical apps to be under an **Organization** account. Decide before review: change the account to Organization (D-U-N-S number needed), or leave Clinic Desk and the medical part of Care out of the Play version.
- The listing must say the app is not a medical device (added to the description above).
