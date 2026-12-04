# Testing and the CI build

## What is covered

The parts where a mistake silently misplaces a tap are pure Java and covered by
JVM unit tests in `app/src/test/java/com/tappaint/`:

| Test | Covers |
| --- | --- |
| `TapScriptParserTest` | groups, `# pause`, comments, comma and bare coordinate forms, colour extraction, warning collection, empty input |
| `RegionMathTest` | image → screen mapping at corners, centre and a known scale point, out-of-image rejection, aspect-locked drags in all four directions, screen clamping, portrait artwork, the ratio guard |
| `RegionTest` | drag normalisation, edge-inclusive `contains`, minimum box size, serialisation round-trip, clamping |
| `PlaybackEngineTest` | tap ordering and delay, group boundaries waiting for Continue, skipping out-of-image taps, pause/resume, finish, stop, active/outside counters, progress text, delay clamping |

Run them with:

```sh
./gradlew testDebugUnitTest
```

The HTML report lands in `app/build/reports/tests/testDebugUnitTest/index.html`.

## What is not covered

- **On-device gesture dispatch.** Unit tests stop at the `Tap` step; whether the
  system accepts a `GestureDescription` over a real painting app can only be
  checked on hardware.
- **The screens.** No instrumentation or screenshot tests. The layout is
  hand-verified on a phone.
- **Painting-app behaviour.** ibisPaint (and others) vary in how long a press must
  last to count as a tap; the 40 ms stroke is the value validated by hand so far.

## The GitHub Actions workflow

`.github/workflows/build-apk.yml` runs on every push, every pull request, and on
demand (`workflow_dispatch`):

1. JDK 17 (Temurin) and the Android SDK are installed; Gradle comes from the
   committed wrapper (`gradle-8.9`).
2. `testDebugUnitTest` — a failing unit test fails the build.
3. `assembleDebug` and `assembleRelease`.
4. APKs are renamed to `TapPaint-<version>-debug.apk` /
   `TapPaint-<version>-release-unsigned.apk` and uploaded as the
   **TapPaint-apk** artifact (90 days).
5. On a `v*` tag they are attached to that GitHub Release.
6. On `main`, they are also pushed to a rolling `build-apk` prerelease so a
   phone can always download the newest build from a stable link.

If unit tests fail, the HTML test report is uploaded as `unit-test-report`.

## Manual smoke test on a phone

1. Install the debug APK.
2. Enable **TapPaint** in accessibility settings; the app should show
   "Accessibility service is on" when you return to it.
3. Load a 2000 × 1000 test image; the status should read "2000 × 1000".
4. Open the box picker: the box appears at the largest correct size, and
   dragging keeps it at 2:1.
5. Load a script with one group of three taps that you can see land (e.g. on a
   notes app grid) and confirm taps arrive one at a time with the set delay.
6. Add `# pause` and a second group; confirm playback stops and only continues
   after **Continue**.
7. Put a tap outside the image bounds in the script and confirm the counter
   reports it and it is never pressed.
8. Press **Pause**, **Resume**, **Stop** from both the app and the notification.
9. Confirm the playback notification appears on Android 13+ (grant the
   notification permission when asked) and that its **Continue** resumes a
   paused run, not only a group stop.
10. Tap **Show box on screen**: the overlay should appear over ibisPaint without a
    crash, with a "Box is on the canvas" notification. Pressing **Clear** or the
    notification's **Hide box** should remove it.
11. Run the calibration script below and check all four dots land on the box
    corners; if they are all offset by the same amount, the region-to-screen
    conversion needs revisiting.

```text
# group: calibration
tap 0 0
tap 1671 0
tap 0 940
tap 1671 940
```

(For a 1672 × 941 image.)
