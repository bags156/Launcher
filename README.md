# Launcher

A pure black, private Android home screen built from blocks you arrange, with modes that switch
on by themselves and search that finds anything on your phone. Made for a OnePlus 15; works on
Android 10 and newer.

## What it does

- **Home screen made of blocks.** Clock (four styles, rolling digits), apps as a row, grid or
  folder, any Android widget, notes with checklists and Markdown, now playing, coming up, and
  frequent apps. Long-press to arrange: drag to move, pull the corner to switch half and full width.
- **Modes.** Each mode has its own blocks, dock, background and, optionally, its own short list of
  apps. Modes switch on by schedule (Morning, Workday, Night), when your car's Bluetooth connects
  (Drive), or when you pick them (Study).
- **Search first.** The keyboard is up as soon as the drawer opens; Enter launches the top match.
  Search covers apps (fuzzy, initials, renamed names, tags), app shortcuts, contacts, calendar
  events and Android settings. It also does sums ("1240*0.22"), unit conversions ("135 f in c"),
  quick actions for numbers, addresses, times and timers, and keyword web shortcuts ("yt lofi").
- **The line under the clock.** The date, plus whatever matters now: what's playing, an alarm in
  the next 12 hours, charging, or your next event.
- **Your look.** Accent colors (or one picked from your photo), Original / Themed / Letters icons,
  pure black, your own photo with dim and blur, or the system wallpaper. Drawer columns, labels,
  status bar.
- **Gestures.** Swipe up or down for apps (you choose), double-tap to lock, swipes for
  notifications, quick settings, a mode menu or any app.
- **Everything else from Kvaesitso you'd miss.** Hidden apps, rename, tags, per-app shortcuts,
  notification dots, work profile and private space sections, backup and restore.

## Privacy

No internet permission, so it can't go online. No accounts, no analytics. Web searches open in your
browser. Notification access and accessibility are optional and only used for dots, music, locking
and the notification shade.

## Install and update with Obtainium

Add `https://github.com/bags156/Launcher` in Obtainium. Each release has one signed `launcher.apk`.
Every build is signed with the public key in `signing/`, so updates install in place; see
`signing/README.md` for what that means. After installing, open Launcher, follow the welcome, and
make it your home app when it asks.

Optional switches it will point you to:

- **Notification access**: notification dots and the music block.
- **Accessibility**: double-tap to lock. On Android 13 and newer, sideloaded apps first need
  App info › ⋮ › Allow restricted settings. OnePlus sometimes turns accessibility off after it
  stops an app in the background; Gestures shows when that has happened.

## Building

```
./gradlew testDebugUnitTest assembleDebug
```

Releases publish on their own when `version.txt` goes up on `main` (see `docs/RELEASING.md`).
Pushing any other branch also runs an emulator and pushes screenshots of each screen to the
`ci-screenshots` branch.

Design notes are in `DESIGN.md`.

## Fonts

Inter and JetBrains Mono, both under the SIL Open Font License (`docs/FONT-LICENSE-*.txt`).
