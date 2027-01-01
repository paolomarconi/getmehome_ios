# Get Me Home! for iPhone

The iPhone version of Get Me Home!, written in Kotlin with **Compose Multiplatform**. It uses the same
server as the Android app (`dubtrack-api` on Cloud Run) and the same cities, fares and artwork.
The Android app is separate and unchanged (`E:\pmarconi\android\getmehome`).

You don't need a Mac. Codemagic builds the app on one of its Macs and sends it to TestFlight, and you
install it on an iPhone from the TestFlight app.

## What's in it

| Tab | What it does |
|---|---|
| Map | Apple Maps with the stops in view, a route's live vehicles, Irish Rail trains, bike share docks and your position; hold a finger on a spot to go there, plan from or to it, or save it |
| Search | Routes and stops by name or number |
| Home | Opening it plans the way home; or plan to anywhere (Apple Maps place search), now or for a later time, in every city; a roller above the best option for earlier and later journeys; walking directions, well lit or without steps if you prefer; the cycling route, on your bike or a hire bike |
| Saved | Destinations, planned journeys, favourite stops and routes, over the city artwork |
| Settings | City dropdown (or nearest city), fare type, the city's fares, share the app, send feedback, tips, privacy policy |

A flashing orange loudhailer marks any route, stop or planned journey with a service announcement; tap it for the details.
The announcements come from the server (`/v1/.../announcements`), and there are none for Belfast.

"Share my trip" (on a planned journey or the map) sends someone a private link to follow you for 30 or 60 minutes. It keeps
going with the screen off: that's the `location` background mode in `Info.plist`, and the blue sign iOS shows. The server and
the page the link opens are in the Android repository (`server/app/trips.py`).

Not on iPhone yet (Android only for now): usage stats and crash logs.

Settings has a tip card ("Buy me a coffee"), paid through Apple's in-app purchase. It needs three **consumable** products in App Store
Connect with the ids `GetMeHomeSmall`, `GetMeHomeMed` and `GetMeHomeLge`; their names and prices come from there. Until they exist the card says
tips aren't available. The desktop test window shows example prices and charges nothing.

## Folders

```
composeApp/src/commonMain   screens and data code shared by iPhone and the desktop test window
composeApp/src/iosMain      iPhone parts: Apple Maps, location, place search
composeApp/src/desktopMain  stand-ins so the screens run in a window on Windows
iosApp/                     the small Swift shell, app icon, Info.plist and Xcode project spec (XcodeGen)
codemagic.yaml              the cloud-Mac build and TestFlight upload
.github/workflows/ios.yml   a quick check on Linux that the shared code compiles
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
3. Open the repo's **Actions** tab. The **Check** workflow compiles the shared code on every push. It doesn't
   cover the iPhone-only parts, which only the Codemagic build compiles.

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

## 5. App Store Connect API key (lets Codemagic sign and upload for you)

1. App Store Connect > **Users and Access** > **Integrations** > **App Store Connect API** > **Team Keys** > **+**.
2. Name `Codemagic`, access **Admin** (needed so the build can create the signing certificate itself).
3. Download the `AuthKey_XXXXXXXXXX.p8` file. You can only download it once, so keep it somewhere safe and
   **never commit it**.
4. Note the **Key ID** and the **Issuer ID** (shown above the list).

## 6. Set up Codemagic

1. Sign up at **codemagic.io/signup** with GitHub. Stay on your **personal account**: the 250 free Mac
   minutes a month don't apply to a Team. A build takes about 19 minutes.
2. **Add application** > **GitHub** > **Install GitHub App**, choose only this repo, then pick it from the
   list and click **Finish: Add application**.
3. In the app's settings, open **Environment variables** and add these four, in a group called exactly `apple`,
   with **Secret** ticked:

| Name | Value |
|---|---|
| `APPLE_TEAM_ID` | your Team ID |
| `ASC_KEY_ID` | the Key ID |
| `ASC_ISSUER_ID` | the Issuer ID |
| `ASC_KEY_P8` | open the .p8 file in Notepad and paste all of it, including the BEGIN/END lines |

4. Optional: add `STADIA_KEY` to the same group, with the Stadia Maps key the Android app uses (`stadiaKey` in its
   `local\stadia.properties`). It turns on cycling routes, walking preferences and walking directions in London.
   Without it the app leaves them out. The key ends up inside the app, so watch its usage in the Stadia dashboard.
   For the desktop test window, copy that file to `local\stadia.properties` here.

## 7. Send a build to TestFlight

In Codemagic, open the app > **Start new build**, choose the branch `main` and the **Upload to TestFlight**
workflow. Builds only start when you start them.

When it's green, wait 10–30 minutes for Apple's processing, then in App Store Connect > your app > **TestFlight**:

- The first time, answer the **export compliance** question if asked. The app says it uses no special
  encryption (standard HTTPS only), so usually it isn't asked.
- **Internal Testing** > **+** > add yourself (and up to 100 people on your team). Internal builds need no review.
- On the iPhone, install **TestFlight** from the App Store, sign in with the same Apple ID, and install Get Me Home!.

Every upload gets a higher build number automatically (1000 + Codemagic's build count). If you delete the app from
Codemagic and add it again the count restarts, so raise the 1000 in `codemagic.yaml` first. The version number is
`APP_VERSION` in the same file, `MARKETING_VERSION` in `iosApp/project.yml` and `VERSION` in `ApiClient.kt` (shown in Settings): raise all
three after each App Store release, because Apple takes no more uploads under a released version number.

## 8. Publishing on the App Store (later)

In App Store Connect: screenshots (6.9" iPhone), description, keywords, support URL, privacy policy URL
(`https://dubtrack-api-n3bcjrk2za-ew.a.run.app/privacy`), **App Privacy** answers (location used for app
functionality, not linked to identity, no tracking), age rating, price Free, then pick the build and
**Submit for Review**. Reviews usually take one or two days.

## Versions

Kotlin 2.3.20, Compose Multiplatform 1.10.3, Ktor 3, iOS 16 or later. App Store uploads need Xcode 26,
which `codemagic.yaml` selects. The app icon is the Android app's map pin, cut from the 1024 px original without its
lettering and centred on white.
