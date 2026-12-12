# CLAUDE.md

@.github/agents/CLAUDE.md

## Autonomous workflow

- Work on a `feat/*` or `fix/*` branch; open a PR with `gh pr create`. Never merge to `master` (it deploys to Play).
- Done means: `./gradlew assembleDebug testDebugUnitTest lintDebug` passes, and UI changes are checked on the emulator in dark and light mode.
- Emulator: use the `WallApp_Test` AVD (`Medium_Phone_API_36.1` has a nearly full `/data` and refuses installs):
  `~/Library/Android/sdk/emulator/emulator -avd WallApp_Test -no-snapshot-save -no-audio &`, then
  `adb install -r app/build/outputs/apk/debug/app-debug.apk` and
  `adb shell monkey -p com.sky.wallapp -c android.intent.category.LAUNCHER 1`. Screenshot with `adb exec-out screencap -p > shot.png`;
  toggle theme with `adb shell cmd uimode night yes|no`.
- Before sending input, check `adb shell dumpsys activity activities | grep topResumedActivity` is `com.sky.wallapp`: the emulator
  may be shared with other work. Find tap targets with `adb shell uiautomator dump`, never fixed coordinates.
- Debug builds talk to the production Firebase project: Download, Save and favourites bump the public `/stats` counters
  (downloads can only go up). Don't tap them while testing unless the test needs it.
- Don't bump `versionCode` or edit `distribution/whatsnew` unless asked to cut a release.
