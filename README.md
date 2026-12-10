# FireHome: an ad-free home screen + phone remote for a Toshiba Fire TV

![Home screen preview](docs/home-preview.png)

## Install or update (Mac or PC on the same Wi-Fi)

```bash
curl -fsSL https://raw.githubusercontent.com/gokulmuralidharan26/firetv-home/main/tools/tuneup.sh | bash -s <tv-ip>
```

This installs the newest FireHome, makes the Home button open it, sets the screensaver, lets it show your
recently used apps, and disables Amazon's ad, promo and data-collection apps. You need `adb`
(`brew install android-platform-tools`) and **ADB Debugging** turned on in Developer Options.

Design previews are rendered from the real screen code with `./gradlew recordPaparazziRelease`
(see `app/src/test/snapshots/images/`).

## What you get

**On the TV (`app/`)**
- A clean home screen with no ads, styled like a modern streaming box: a big photo across the top with the time, a row of your main apps that lift and tilt as you move, and every other app one press Down on a blurred background.
- No ads and no sponsored rows. It has a big clock and date, the weather, and your apps: Netflix, Prime Video, YouTube, Hulu, HBO Max and Spotify. A tile only shows up if that app is installed.
- A **Now playing** pill that shows what Spotify, YouTube and other apps are playing.
- Background photos are **New York City skylines** from Wikimedia Commons (credited on screen), your own **Google Photos shared album**, or Bing's photo of the day. You choose separately for the home screen and the screensaver, in the phone remote's **More** tab.
- After 3 minutes idle (you can change this), a **screensaver slideshow** starts. It shows those photos, slowly panning and zooming, with the clock and weather on top. It is also registered as the TV's system screensaver, so it appears inside other apps too.
- A **QR code** in the corner. Scan it with your phone camera and the remote opens.
- An **All apps** grid, a **Settings** shortcut, and a **Setup & tune-up** screen.
- **One-button tune-up.** It makes the Home button open this screen, disables Amazon's ad, promo and telemetry apps, turns off ad tracking and speeds up animations. All of it is reversible with **Undo everything**. You don't need a computer.

**On your phone** (served by the TV at `http://<tv-ip>:8765`)
- D-pad, OK, Back, Home and Menu. Hold an arrow to repeat it.
- A **swipe touchpad mode**: swipe to move, tap for OK, long-press for Back.
- Play/pause, rewind, fast-forward, volume, mute and power.
- **Type on the TV from your phone's keyboard**, which helps a lot for searches and passwords.
- Launch any app, set a sleep timer, start the wallpaper, and set your weather city and idle time.
- Use **Share → Add to Home Screen** and it opens like a normal app.

## 1. Get the APK

**Already built:** [`dist/FireHome-v1.4.apk`](dist/FireHome-v1.4.apk). Skip to step 2.

To build it yourself after changing the code:


**Easiest way:** install [Android Studio](https://developer.android.com/studio). Choose **Open** and select this folder, then use **Build › Build App Bundle(s)/APK(s) › Build APK(s)**.

**Command line** (you need the Android SDK installed and `ANDROID_HOME` set):
```bash
./gradlew assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```

## 2. Prepare the TV (2 minutes)
1. Go to **Settings › My Fire TV › About** and click your TV's name **7 times**. This unlocks Developer Options.
2. Go to **Settings › My Fire TV › Developer Options**:
   - Turn **ADB Debugging** ON.
   - Turn **Install unknown apps** (or *Apps from Unknown Sources*) ON.
3. Find the TV's IP address under **Settings › My Fire TV › About › Network**.

> Check **About › Fire TV OS**. This works on Fire OS 7 and 8, which are Android-based and run on all Toshiba Fire TVs so far. It will **not** work on Amazon's newer *Vega OS*, which can't sideload Android apps.

## 3. Install it
From the computer, with [platform-tools](https://developer.android.com/tools/releases/platform-tools) installed:
```bash
adb connect <tv-ip>:5555        # press "Allow" on the TV
adb install -r app/build/outputs/apk/release/app-release.apk
```
(Another option: upload the APK to Google Drive or Dropbox and open the link with the free **Downloader** app on the TV.)

## 4. First run
1. Open **FireHome** from *Your Apps & Channels*.
2. Go to **Setup & tune-up › Run tune-up**. When the TV asks **"Allow USB debugging?"**, tick **Always allow** and press **OK**. If the tune-up stopped at that prompt, run it again.
3. Press the Home button on the Fire TV remote. You should land on the new screen.
4. Scan the QR code with your phone to open the remote.

## Remote controls

- **Hold OK on a home app:** Move it with the arrows (OK to drop) or Remove from Home.
- **Hold OK in All Apps:** Add to Home / Remove from Home, or Hide from All Apps.
- **Appstore:** use the Appstore button in All Apps (or a "Get in Appstore" tile). FireHome steps aside while you browse and install.
- **Updates:** Setup › Check for Update on the TV, or More › Check for update on the phone remote. FireHome downloads the newest version from this repo and installs itself (needs ADB Debugging on). To publish one, bump the version, put the APK in `dist/` and update `dist/version.json`.
- **Escape hatch:** press **Back 10 times** on the home screen to pause FireHome and go to Amazon's home. Opening FireHome again turns it back on.

## How it works (and the honest limits)
- **Home button:** Fire OS won't let a third-party app become the default home screen. Amazon blocked that in 2023. So an accessibility service watches for Amazon's home screen and instantly opens this one on top. You may see a split-second flash of the Amazon screen. A future Fire OS update could break this. If that happens, the app still works from *Your Apps*.
- **Bloatware:** apps are *disabled* with `pm disable-user`, not deleted. Amazon's launcher, Appstore, Live TV/inputs, Settings and Alexa are deliberately left alone, because removing them breaks the TV. That list is `Tuneup.neverTouch`. Package names differ between models, so any that aren't on your TV are skipped.
- **Phone remote:** a small web server runs inside the app. Key presses go through the TV's own ADB, which is why ADB Debugging must stay on. It only works on your home Wi-Fi and has no password, so anyone on your Wi-Fi could use it.
- **Weather:** Open-Meteo (free, no account). The rough location comes from your IP address until you set a city in the remote's **More** tab.

## Customizing
- **Change the app tiles:** edit `favorites` in `AppCatalog.kt`.
- **Change the debloat list:** edit `bloat` in `Tuneup.kt`.
- **Change the remote's look:** edit `app/src/main/assets/remote/index.html`.
