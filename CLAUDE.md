# CLAUDE.md

@.github/agents/CLAUDE.md

## Autonomous workflow

- Work on a `feat/*` or `fix/*` branch; open a PR with `gh pr create`. Never merge to `master` (it deploys to Play).
- Done means: `./gradlew assembleDebug testDebugUnitTest lintDebug` passes, and UI changes are checked on the emulator in dark and light mode.
- Emulator: `~/Library/Android/sdk/emulator/emulator -avd Medium_Phone_API_36.1 -no-snapshot-save -no-audio &`, then
  `adb install -r app/build/outputs/apk/debug/app-debug.apk` and
  `adb shell monkey -p com.sky.wallapp -c android.intent.category.LAUNCHER 1`. Screenshot with `adb exec-out screencap -p > shot.png`;
  toggle theme with `adb shell cmd uimode night yes|no`. If install fails for storage, `adb uninstall com.sky.wallapp` first.
- Don't bump `versionCode` or edit `distribution/whatsnew` unless asked to cut a release.
