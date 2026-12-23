# Get Me Home! for iPhone

The iPhone version of Get Me Home!, written in Kotlin with **Compose Multiplatform**. It uses the same
server as the Android app (`dubtrack-api` on Cloud Run) and the same cities, fares and artwork.
The Android app is separate and unchanged (`E:\pmarconi\android\getmehome`).

You don't need a Mac. GitHub builds the app on one of its Macs and sends it to TestFlight, and you
install it on an iPhone from the TestFlight app.

## What's in it (version 1)

| Tab | What it does |
|---|---|
| Map | Apple Maps with the stops in view, a route's live vehicles, and your position |
| Search | Routes and stops by name or number |
| Home | "Get me home" in one tap, or plan to anywhere (Apple Maps place search); walking directions |
| Saved | Favourite stops and saved places, over the city artwork |
| Settings | City dropdown (or nearest city), fare type, the city's fares, privacy policy |

Not in version 1 (Android only for now): tip jar, planned journeys for later times, bike share, the trains
overlay, usage stats and crash logs.

## Folders

```
composeApp/src/commonMain   screens and data code shared by iPhone and the desktop test window
composeApp/src/iosMain      iPhone parts: Apple Maps, location, place search
composeApp/src/desktopMain  stand-ins so the screens run in a window on Windows
iosApp/                     the small Swift shell, app icon, Info.plist and Xcode project spec (XcodeGen)
.github/workflows/ios.yml   the cloud-Mac build and TestFlight upload
codemagic.yaml              the same build and upload on Codemagic
```

## 1. Try it on this PC first (optional, no Apple account)

Double-click `scripts\run-desktop.bat`. The first run downloads Gradle and the libraries (a few minutes).
A phone-sized window opens with the real screens and live data. The map is a list here, there's no GPS
(plans start from the city centre) and place search only works on the iPhone.

## 2. Put the code on GitHub

1. On github.com: **New repository**, name it e.g. `getmehome-ios`, **Private**, no README.
2. Double-click `scripts\setup-git.bat`. It copies the build workflow into `.github\workflows\` (from
   `scripts\ios-workflow.yml`) and makes the first commit. Then, in a Command Prompt:
   ```
   cd /d E:\pmarconi\iOS
   git remote add origin https://github.com/YOUR-NAME/getmehome-ios.git
   git push -u origin main
   ```
   If you change `scripts\ios-workflow.yml` later, run setup-git.bat again (or copy it over yourself).
3. Open the repo's **Actions** tab. The **iOS** workflow runs on every push and builds for the iPhone
   simulator. That needs no Apple account, so it's how you'll find out if the code compiles (about 15–25 minutes the first
   time). If it fails, copy the red error lines to me.

## 3. Apple Developer Program

1. Sign up at **developer.apple.com/programs/enroll** with your Apple ID: **Individual**, $99 a year.
   Approval usually takes a day or two.
2. When approved, open **developer.apple.com/account** > **Membership details** and note your **Team ID**
   (10 characters).

## 4. Create the app in App Store Connect

1. **appstoreconnect.apple.com** > **Apps** > **+** > **New App**.
2. Platform **iOS**, name **Get Me Home!** (if it's taken, try "Get Me Home! Transit"), language English (UK),
   bundle ID: choose **ie.getmehome.app**. If it's not in the list, register it first at
   developer.apple.com/account > **Identifiers** > **+** > App IDs > App, Explicit, `ie.getmehome.app`.
   SKU: `getmehome-ios`.

## 5. App Store Connect API key (lets GitHub sign and upload for you)

1. App Store Connect > **Users and Access** > **Integrations** > **App Store Connect API** > **Team Keys** > **+**.
2. Name `GitHub`, access **Admin** (needed so the build can create the signing certificate itself).
3. Download the `AuthKey_XXXXXXXXXX.p8` file. You can only download it once, so keep it somewhere safe and
   **never commit it**.
4. Note the **Key ID** and the **Issuer ID** (shown above the list).

## 6. GitHub secrets

GitHub repo > **Settings** > **Secrets and variables** > **Actions** > **New repository secret**, four times:

| Name | Value |
|---|---|
| `APPLE_TEAM_ID` | your Team ID |
| `ASC_KEY_ID` | the Key ID |
| `ASC_ISSUER_ID` | the Issuer ID |
| `ASC_KEY_P8` | open the .p8 file in Notepad and paste all of it, including the BEGIN/END lines |

## 7. Send a build to TestFlight

GitHub > **Actions** > **iOS** > **Run workflow** (leave "Sign and upload" ticked) > **Run workflow**.
Or push a tag: `git tag v1.0.0 && git push --tags`.

When it's green, wait 10–30 minutes for Apple's processing, then in App Store Connect > your app > **TestFlight**:

- The first time, answer the **export compliance** question if asked. The app says it uses no special
  encryption (standard HTTPS only), so usually it isn't asked.
- **Internal Testing** > **+** > add yourself (and up to 100 people on your team). Internal builds need no review.
- On the iPhone, install **TestFlight** from the App Store, sign in with the same Apple ID, and install Get Me Home!.

Every upload gets a higher build number automatically (100 + the run number).

## Codemagic (Mac builds when GitHub has none free)

GitHub is often short of Macs and cancels the build after 15 minutes. Codemagic has its own, and
`codemagic.yaml` makes it do the same signed build and TestFlight upload.

1. Sign up at **codemagic.io/signup** with GitHub. Stay on your **personal account**: the 250 free Mac
   minutes a month don't apply to a Team.
2. **Add application** > **GitHub** > **Install GitHub App**, choose only this repo, then pick it from the
   list and click **Finish: Add application**.
3. In the app's settings, open **Environment variables** and add the four values from section 6, with the same
   names, in a group called `apple`, with **Secret** ticked.
4. **Start new build**, choose the branch and the **Upload to TestFlight** workflow.

Builds only start when you start them. Their build numbers begin at 1001, so they can't clash with GitHub's.
If you delete the app from Codemagic and add it again its count restarts, so raise the 1000 in
`codemagic.yaml` first. The version number is `APP_VERSION` in the same file.

## 8. Publishing on the App Store (later)

In App Store Connect: screenshots (6.9" iPhone), description, keywords, support URL, privacy policy URL
(`https://dubtrack-api-n3bcjrk2za-ew.a.run.app/privacy`), **App Privacy** answers (location used for app
functionality, not linked to identity, no tracking), age rating, price Free, then pick the build and
**Submit for Review**. Reviews usually take one or two days.

## Versions

Kotlin 2.3.20, Compose Multiplatform 1.10.3, Ktor 3, iOS 16 or later. App Store uploads need Xcode 26,
which the workflow selects. The app icon is the Play Store icon (512 px, scaled up); a 1024 px original
would look sharper.
