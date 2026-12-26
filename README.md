# Standing from the edge

Owner: Raizo Al Bariki. Package: `com.raizo.standingfromtheedge`.

A Kotlin + XML Views Android app for edge handles, side-specific radial pie menus,
a floating cursor with a bottom trackpad, global system actions, an optional
generic Shizuku bridge, an app launcher and an OpenAI-compatible AI assistant slice.

Built for unrooted Android 16. `compileSdk 36`, `targetSdk 36`, `minSdk 30`, JDK 17.
No Compose is used.

## Pinned toolchain

| Component | Version |
| --- | --- |
| Android Gradle Plugin | 8.13.2 |
| Gradle (wrapper) | 8.14.3 |
| Kotlin Gradle Plugin | 2.3.21 |
| Shizuku API and Provider | 13.1.5 |
| Android SDK Platform / Build Tools | 36 / 35.0.0 |
| JDK | 17 |

All versions are exact and mutually compatible: AGP 8.13.2 requires Gradle 8.13+
and JDK 17, supports compileSdk 36, and bundles R8 8.13.19 for Kotlin 2.3.
Kotlin 2.3.21 supports AGP 8.2.2 through 8.13.x.

## Repository layout

Every source file lives on the `main` branch, so a fresh clone or the GitHub
web page shows the whole project and not just this README:

```text
.github/workflows/build.yml   CI: builds the debug APK on every push
app/                          Android module (Kotlin + XML Views, AIDL, resources)
app/src/main/java/...         29 Kotlin files: overlay, settings, launcher, ui, accessibility
app/src/main/res/             layouts, drawables, values (strings, styles, themes)
app/keystore/debug.keystore   fixed debug signing key
gradle/ gradlew gradlew.bat   Gradle 8.14.3 wrapper
build.gradle.kts              pinned AGP 8.13.2 / Kotlin 2.3.21 / SDK 36
settings.gradle.kts           project name and module include
```

## Download the APK

Open **Releases** and take `app-debug.apk` from the `latest` release, or use the
direct link:

```text
https://github.com/barikia4-afk/Standing-from-the-edge/releases/download/latest/app-debug.apk
```

Every green build on `main` replaces that file, so the link is always the newest
working APK.

The checked-in `app/keystore/debug.keystore` (PKCS12, alias `androiddebugkey`,
password `androiddebug`) signs every debug build from GitHub Actions with the
same key, so a new APK installs over the previous version.

## Run the build

### GitHub Actions (recommended)

1. Open the repository on GitHub and select the **Actions** tab.
2. Choose **Build debug APK** and click **Run workflow**, or just push a commit.
3. When the job finishes, download the `standing-from-the-edge-debug` artifact and
   unzip it to get `app-debug.apk`.

The workflow installs `platforms;android-36` and `build-tools;35.0.0`, then runs
`./gradlew :app:assembleDebug` on JDK 17.

### Local build

Requires Android SDK platform 36, build tools 35.0.0 and JDK 17:

```sh
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.

## Install and grant permissions

1. Transfer `app-debug.apk` to the phone and open it. Android asks to allow
   installation from this source; allow it.
2. On every launch the dark entry screen shows "Raizo" and "Standing from the
   edge", then fades into Home after about 1.5 seconds. Tap to skip.
3. On **Home**, use the checklist **Fix** buttons:

   - **Display over other apps**: allow the overlay so handles and pies can draw.
   - **Accessibility service**: enable "Standing from the edge" in Android
     Accessibility settings. This provides global actions, context detection,
     and tap/swipe gestures without Shizuku.
   - **Notifications**: allow notifications so the foreground service can show
     its persistent Stop / Pause notification.
   - **Battery optimization exception**: select "Don't optimize" so the overlay
     is less likely to be stopped while the screen is off.
   - **Restricted settings (sideloaded apps)**: on Android 13+, a sideloaded app
     starts with Accessibility blocked. Go to **Settings > Apps > Standing from
     the edge > three-dot menu > Allow restricted settings**, then return and
     enable the Accessibility service. The Home screen explains this too.

4. Optional: install **Shizuku** and start it. On an unrooted Android 11+ phone,
   start Shizuku using Wireless Debugging following Shizuku's own instructions.
   Shizuku must be restarted after every reboot. Then tap **Grant permission**
   on Home. The four states shown are Not installed, Not running, Denied and
   Granted; a lost binder is reported as Disconnected.

Home also has a **Run self test** button that reports the current status of the
master switch, overlay service, permissions and Shizuku bridge.

## Using the app

- **Master switch** (top bar): turns all handles and menus off without deleting
  settings.
- **Handles**: two small independent edge windows are active at once. A touch or
  swipe on the right opens the right pie; a touch or swipe on the left opens the
  left pie. Only one pie is shown at a time. The pie retracts on release or
  after the configured timeout (default 5 seconds).
- **Slices**: choose Side (Left / Right) and Context (Default, Landscape,
  Keyboard open, Chosen apps). Each combination has its own slice order and
  inner circle color, up to 8 slices. Add, remove and reorder with the arrows.
  For "Chosen apps", pick the packages that activate that context. The default
  layout puts apps and AI on the left, cursor and system actions on the right.
- **Look**: choose one of six presets (NavBarPlus default, Expressive, Glass,
  Noir, Dot, Retro), adjust pie radius, default inner circle colors, cursor
  color and cursor trail.
- **Handle**: choose one of eight distinct styles (Pill, Thread, Glow, Beads,
  Drop, Moon, Tab, Aurora), edit length, thickness, vertical position %,
  visibility %, distance from edge, and "Stay above keyboard". Color can follow
  the theme, be the flat accent color, use a high-contrast color, or a custom
  picked color, and the swatch previews it live. "Same on both sides" mirrors
  style and color to the other side. A floating bar at the bottom of the page
  carries five shortcuts: edit the left side, edit the right side, previous
  style, next style, and pick a color.
- **Settings**: menu timeout, haptics, cursor speed, invert X / invert Y / both,
  trackpad zone, cursor auto-hide, real mouse injection, app launcher mode
  (Normal / Split / Freeform), AI endpoint, backup and restore, and full reset.

### Cursor and trackpad

Tap the Cursor slice to show the floating pointer, its always-visible close
button and the bottom trackpad zone. Move a finger on the trackpad to move the
pointer with relative movement; the finger stays at the bottom and never covers
the target. Tap to click, hold for long press, use **SCROLL OFF / SCROLL** chip
(or a two-finger vertical swipe) to scroll, and drag after a long press.

- **With Shizuku**: `CoreUserService` injects real `SOURCE_MOUSE` MotionEvents
  (and scroll/key events) from Shizuku's shell identity so Termux:X11 and VNC
  viewers receive pointer movement.
- **Without Shizuku**: the overlay pointer moves visually and taps/swipes are
  dispatched through the AccessibilityService. Hover and real mouse movement
  need Shizuku; the app tells you this when you enable the cursor.

### AI assistant slice

In Settings, enter an OpenAI-compatible base URL (for example
`https://api.openai.com/v1` or `http://127.0.0.1:1234/v1`), a model name and an
API key. The key is encrypted with an Android Keystore AES-GCM key before being
saved. Plain HTTP is allowed only for `127.0.0.1` and `localhost`; all other
endpoints require HTTPS.

Tapping an AI slice reads visible screen text on demand, skips password fields,
and opens a preview screen. Nothing is sent to the endpoint until you review the
preview and tap **Send to endpoint**. Actions: Ask about this page, Translate,
and general AI assistant.

### App launcher slice

Tapping the App launcher slice shows a list of installed launchable apps
(queried with a MAIN/LAUNCHER intent filter). Choose an app to open it in the
mode selected in Settings: Normal, Split screen / adjacent, or Freeform. If
freeform is unsupported on the phone, the app opens normally and a message
explains why.

## Android limitations and safe fallbacks

- The handle is drawn flush against the screen edge on both sides, and its touch
  strip registers a back-gesture exclusion rect so a drag on the handle does not
  trigger swipe-back. That exclusion is capped by Android at about 200 dp along
  the edge, so swipe-back keeps working everywhere else. The "distance from edge"
  setting only moves the pie menu anchor inward, never the handle itself.
- Freeform windows depend on device support and developer options; otherwise
  the launcher falls back to a normal launch with a clear message.
- Split screen / adjacent launching behaves as a normal launch when the device
  is not already in split-screen mode.
- On restricted or secure screens, global actions and screenshots can be
  blocked by Android. The app catches the failure and shows a short message.
- Android may block background foreground-service starts or boot restoration;
  when that happens the app shows a notification asking you to open it once to
  re-enable the overlay. Shizuku on unrooted devices always needs restarting
  after a reboot.
- All overlay windows are small and sized around visible content; the cursor
  window is marked not touchable. Stop, Pause, or turning off the master switch
  removes every overlay view so no invisible touch-blocking window is left.

## Verification status

The GitHub Actions build from a clean checkout compiles the Kotlin, XML and AIDL
sources and produces the debug APK artifact. Runtime behavior on a physical
Android 16 device or emulator has not been tested in the build environment; see
the final report for the exact list of checked and untested items.
