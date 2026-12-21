# Launcher

A pure black, private Android home screen built from blocks you arrange, with modes that switch
on by themselves and search that finds anything on your phone. Made for a OnePlus 15; works on
Android 10 and newer.

## What it does

- **Clock, widgets, then your apps under your thumb.** The top holds blocks: the clock (four
  styles), apps as a row, grid or folder, any Android widget, notes with checklists and Markdown,
  now playing, coming up. The bottom holds your apps: rows you pin, plus a row of your most used
  apps that only changes while the screen is off. Long-press a block and drag to move it; in edit
  mode, drag pinned apps between slots.
- **Glass over your photo.** Every surface is frosted glass over your own picture, and the accent
  comes from it. Or pure black.
- **Modes.** Each mode has its own blocks, pinned apps, background and, optionally, its own short
  list of apps. Modes switch on by schedule (Morning, Workday, Night), at a saved place, during
  calendar events, when your car's Bluetooth connects (Drive), when you pick them (Study), or with
  Do Not Disturb (Quiet).
  Any mode can stay on during Do Not Disturb; Workday and Drive do by default.
- **Minimal on Do Not Disturb.** Quiet turns the home screen into a thin clock and a short list of
  app names of its own; the drawer lists names only. Long-press to reorder, remove or add names;
  swipe them sideways for your most-used apps. Any mode can go minimal.
- **Quiet hours.** The Do Not Disturb mode can keep its own schedule: the launcher turns on its own
  Do Not Disturb (Quiet, with your usual exceptions) and off again, so the Do Not Disturb gesture
  can always end it. Android 15 and newer only let an app end Do Not Disturb that it started.
- **A most-used row that knows the time.** It ranks apps by what you open at this hour (weekdays
  and weekends apart) and in this mode, with old habits fading over a few weeks. Swipe it sideways
  for the next apps; your pinned rows stay put.
- **A pause before distracting apps.** Mark apps distracting and turn the pause on in modes such as
  Quiet or Workday: opening one shows a breathing circle first, with Open after a few seconds.
- **What you missed.** When Do Not Disturb ends, a card on home sums up what came in, by app.
- **Your apps.** One slim frosted strip under the clock with live numbers from your own apps:
  readiness, sleep, activity and steps from Oura Ring, the car's locks and how fresh that is from
  Hyundai Lock (with a one-tap Lock when it's unlocked), and the mug's temperature from Ember Mug.
  Each app shares a few values on the phone only; see [docs/signals.md](docs/signals.md).
- **Drive.** Enable it in Modes for a black home screen with a thin clock and four configurable
  shortcuts. Android Auto can turn it on, and the selected car's Bluetooth still works. Use phone
  restores your usual launcher until you lock. Skip this trip waits for the next connection.
- **A drawer like Kvaesitso's.** A page of favorites (yours, topped up with apps you use often),
  your tags as chips, then A to Z with a letter bar.
- **Search first.** The search bar opens the drawer with the keyboard up; Enter launches the top match.
  Search covers apps (fuzzy, initials, renamed names, tags), app shortcuts, contacts, calendar
  events and Android settings. It also does sums ("1240*0.22"), unit conversions ("135 f in c"),
  quick actions for numbers, addresses, times and timers, and keyword web shortcuts ("yt lofi").
- **The line under the clock.** The date, plus whatever matters now: what's playing, an alarm in
  the next 12 hours, charging, or your next event.
- **Your look.** Accent colors (or one picked from your photo), Original / Themed / Letters icons,
  icon size from 60% to 100% with a live preview in Look › Icons,
  Default / Round / Rounded square shapes for supported app icons,
  pure black, your own photo with dim and blur, or the system wallpaper. Drawer columns, labels,
  status bar.
- **Gestures.** Swipe up or down for apps (you choose), double-tap to lock, swipes for
  notifications, quick settings, a mode menu or any app. Any gesture can open your apps too.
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

- **Notification access**: notification dots, the music block and the What you missed card.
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
