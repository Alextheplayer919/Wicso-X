# TapPaint

**Plays back a list of exact screen taps inside a region you choose, so a painting app can be drawn into by script.**

TapPaint is an Android app that taps the screen for you from a coordinate list. You drag a box over the part of the canvas you want to work in, load a tap script, and it presses each point one at a time. **Scripts are written in your image's own pixel coordinates** — TapPaint converts each one to the matching screen point inside the box, and taps that fall outside the image or the box are skipped.

Built for map making in ibisPaint: bucket taps for base fills, brush taps for coastlines, borders and texture.

> **Status:** the repository currently contains the v1.0.0 workspace — the app shell and its tested tap logic. This is not a published or store-ready build. The APK is compiled by GitHub Actions on every push.

---

## How it works

1. **Load your image.** TapPaint reads its width and height. The image is only used for its dimensions and a preview; it is never uploaded or modified.
2. **Write or load a script** in the image's pixel coordinates (`tap 842 311` = 842 px across, 311 px down on the artwork).
3. **Show the box on screen.** The box floats over your painting app (needs the "draw over other apps" permission). Drag a **corner handle** to resize — the box stays locked to the image's aspect ratio — or drag inside it to move it. A plain tap never changes the box, and while playback runs the box window cannot receive touches at all.
4. **Press Start.** TapPaint converts each tap, checks it lands inside the box, and presses it. Taps outside the image or box are skipped and counted.
5. **At the end of each group it pauses** so you can change brush, colour or tool in your painting app, then you press **Continue**.

Taps are single stationary presses — never swipes — so every press is exact. Playback runs over other apps through Android's Accessibility Service, with a notification carrying **Pause / Continue / Stop**.

## Features

- **Image import** — width and height are read from the file; a private copy is kept for the preview.
- **Floating region box** over any app, locked to the image's aspect ratio, resized only from its corner handles, and non-touchable during playback so taps fall through to the canvas.
- **Image-pixel scripts** — `tap 842 311` means the artwork, not the screen.
- **Taps, lines and curves** — `tap` presses a point, `brush` drags a straight or zig-zag line, `curve` smooths through the points, `blob`/`shape` close the loop for coastlines and islands. Any direction: diagonals, spirals, complex outlines.
- **Grouped scripts** with a pause between groups, and per-group brush `speed`.
- **Relative points** (`+60 -20`) for repeating patterns such as island chains.
- **Adjustable delay** between taps (50–2000 ms; shorter gaps would cancel the previous gesture).
- **Pause, resume and stop**, from the app, the floating pad or the notification (Android 13+ asks for the notification permission once).
- **Share-to-TapPaint** for a script sent from a notes app, a file manager or Dropbox.
- **Works over any app** — the box and the Start/Stop pad are a floating overlay (draw-over-apps permission, `specialUse` foreground service), and the taps come from the Accessibility Service. No screen reading, no swipe gestures, no network.

## Script format

Plain text, one tap per line, grouped under colour or tool headers:

```text
# group: base fill, color #c9a84c
tap 412 880
tap 530 910

# pause

# group: coast dots

tap 300 700
tap 304 702
```

- `# group: <label>` starts a group; an optional `color #rrggbb` is kept for reference.
- `tap x y` adds a point. `x y`, `x, y` and `x,y` are also accepted, so coordinates copied from a spreadsheet work.
- `# pause` ends the current group and inserts the tool-change stop.
- Any other `#` or `//` line is a comment. Blank lines are ignored.
- Unreadable lines are skipped and reported in the app rather than failing the whole file.

Coordinates are always in the imported image's pixel space. A tap at the bottom-right pixel of a 2000 × 1000 image is `tap 1999 999`.

## Build the APK

The GitHub Actions workflow in [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) builds, tests and publishes the APK:

| Trigger | Result |
| --- | --- |
| Push to any branch / pull request | Unit tests run, debug + release APKs built, uploaded as the **TapPaint-apk** workflow artifact |
| Push to `main` | Same, plus a rolling `build-apk` prerelease with the newest APKs |
| Tag `v*` (e.g. `v1.0.0`) | Release APKs attached to that GitHub Release |

APK files are named `TapPaint-<version>-debug.apk` and `TapPaint-<version>-release-unsigned.apk`.

To build locally you need JDK 17 and the Android SDK (platform 35, build-tools 35):

```sh
./gradlew testDebugUnitTest   # pure-logic unit tests
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease     # unsigned release APK
```

The wrapper jar ships in `gradle/wrapper/`, so only JDK 17 and the SDK are needed — no Gradle install.

### Signing a release APK

Release builds are unsigned. For a sideloadable signed APK, create a keystore and add the four values as repository secrets, then apply them in `app/build.gradle.kts`:

```sh
keytool -genkey -v -keystore tappaint.jks -keyalg RSA -keysize 2048 -validity 10000 -alias tappaint
```

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | `base64 -w0 tappaint.jks` |
| `KEYSTORE_PASSWORD` | keystore password |
| `KEY_ALIAS` | `tappaint` |
| `KEY_PASSWORD` | key password |

`*.jks` and `keystore.properties` are git-ignored on purpose — never commit signing material.

## Install and run on a phone

1. Sideload the debug APK (`adb install TapPaint-1.0.0-debug.apk` or open it on the device).
2. Open TapPaint and enable **TapPaint** in **Open accessibility settings**, plus **draw over other apps** when it asks (needed for the floating box).
3. Load your image, then drag the region box over the image as it appears in your painting app.
4. Load the script, set the delay, press **Start**, and switch to the painting app.

## Repository layout

```
app/src/main/java/com/tappaint/
  MainActivity.java              one-page setup screen
  OverlayService.java            floating box + Start/Stop pad over other apps
  BoxOverlayView.java            box drawing, corner-handle resize (inert unless editing)
  ControlPadView.java            the small draggable play/stop pad
  TapAccessibilityService.java   dispatches the taps, notification controls
  ControlReceiver.java           notification Pause / Continue / Stop
  ScriptShareActivity.java       Share → TapPaint script import
  PlaybackEngine.java            playback state machine (pure logic)
  TapScriptParser.java           script parsing (pure logic)
  RegionMath.java                image pixels → screen points (pure logic)
  Region.java, Numbers.java      geometry helpers
  AppState.java, Artwork.java    persisted setup and artwork copy
app/src/test/java/com/tappaint/ JVM unit tests for the pure logic
docs/                            script format, design notes, testing
```

## Limits and privacy

- No network permission, no accounts, no analytics. Artwork and scripts stay on the device.
- The accessibility service performs gestures only; it does not read screen content or accessibility events.
- TapPaint sends taps, so it can also press things outside your painting app if a script points there. The region box is the guard — keep it tight to the canvas, and press **Stop** if a script behaves unexpectedly.
- Gesture dispatch may be refused while a system dialog, permission prompt or secure window is in front; that tap is dropped and playback continues.

## Documentation

- [Script format details](docs/SCRIPT_FORMAT.md)
- [Example scripts](scripts/) — a capital E, a generated island map, and the generator itself
- [Design and playback model](docs/DESIGN.md)
- [Testing and the CI build](docs/TESTING.md)
