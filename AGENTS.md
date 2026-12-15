# Working on Launcher

A native Android home screen in Kotlin and Jetpack Compose. The owner's phone is a OnePlus 15 on
ColorOS. Read `DESIGN.md` before changing anything visual.

- Keep the application ID `dev.bags156.launcher` and the signing key in `signing/`. Never replace
  the key: installed copies couldn't update.
- Releases publish when `version.txt` rises on `main`. Add `docs/releases/vVERSION.md` with the
  notes. Obtainium tracks GitHub Releases.
- Saved data is `LauncherData` (data/Model.kt) as JSON. Every field needs a default so old files
  and backups load; add a test in `DataTest` when the format changes.
- No INTERNET permission and no third-party runtime libraries beyond AndroidX and Compose.
- Run `./gradlew testDebugUnitTest lintDebug assembleDebug` after changes. Pushing a branch other
  than main also produces emulator screenshots on the `ci-screenshots` branch.
- The only key in Git is the deliberately public `signing/public-release.p12`. Keep other keys,
  credentials, device logs and personal screenshots out of Git.
