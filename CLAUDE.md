# CLAUDE.md

@.github/agents/CLAUDE.md

## Autonomous workflow

- Work on a `feat/*` or `fix/*` branch; open a PR with `gh pr create`. Never merge to `master` (a new `versionCode` there goes to Production).
- Done means: `./gradlew assembleDebug testDebugUnitTest lintDebug` passes, and UI changes are checked on the emulator in dark and light mode.
- Emulator: other sessions on this machine also run emulators, so use your own AVD on your own port and pass
  `-s emulator-<port>` to every adb command (plain `adb` picks whichever device is attached). For WallApp:
  `~/Library/Android/sdk/emulator/emulator -avd WallApp_Agent -port 5590 -no-snapshot-save -no-audio &`, then
  `adb -s emulator-5590 install -r app/build/outputs/apk/debug/app-debug.apk` and
  `adb -s emulator-5590 shell am start -n com.sky.wallapp/.MainActivity`. Screenshot with `adb -s emulator-5590 exec-out screencap -p > shot.png`;
  toggle theme with `adb -s emulator-5590 shell cmd uimode night yes|no`. Check `adb devices` first that the port is free.
- Before sending input, check `adb shell dumpsys activity activities | grep topResumedActivity` is `com.sky.wallapp`: the emulator
  may be shared with other work. Find tap targets with `adb shell uiautomator dump`, never fixed coordinates.
- Debug builds talk to the production Firebase project: Download, Save and favourites bump the public `/stats` counters
  (downloads can only go up). Don't tap them while testing unless the test needs it.
- Don't bump `versionCode` or edit `distribution/whatsnew` unless asked to cut a release.
