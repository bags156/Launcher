# Signals: your apps on the home screen

The "Your apps" block shows live values that your own apps share, in one slim strip under the
clock: today's readiness, sleep, activity and steps from Oura Ring, the car's lock state from
Hyundai Lock, the mug's temperature from Ember Mug. Each row is one value with its caption (or
title) under it, in the apps' order and then each app's own row order. A value turns red when its
state is `attention`; its action, if any, takes the place of the caption. Each app
keeps its data; the launcher only reads a few values while Home is visible and never sends them
anywhere (it has no internet permission).

## The contract

Each app exposes a read-only content provider.

- **Authority:** `<applicationId>.signals`, for example `io.github.bags156.hyundailock.signals`.
- **Rows:** `content://<authority>/signals`. One row per value. Return an empty cursor when there's
  nothing worth showing (for example, the mug isn't connected).
- **Columns** (only `id`, `title` and `value` are required; unknown columns are ignored):

| Column | Type | Meaning |
|---|---|---|
| `id` | text | Stable key, like `car` |
| `title` | text | Short label, like `Car` (24 characters at most) |
| `value` | text | The value, like `Locked` or `84` (24 at most) |
| `detail` | text, optional | One short line, like `Auto-lock in 2 min` (40 at most) |
| `state` | text | `ok`, `attention` (shown first, in warm red), `busy` (spinning ring) or `idle`. A real reading is drawn in white whatever its state; only a stand-in like `—` is softer |
| `caption` | text, optional | A few words for under the value where room is tight, like `4h ago` (14 at most); the title is used when absent |
| `progress` | real, optional | 0 to 1, how full (kept for later; tiles don't draw it yet) |
| `action` | text, optional | A button label, like `Lock` |
| `updated` | integer | When the value was last true, in epoch milliseconds |
| `opens` | text, optional | What a tap opens instead of your app: a package name, or `weather` for the phone's weather app (the one whose widget is placed, else one called Weather) |

- **Action:** `ContentResolver.call(uri, "action", <id>, null)` runs the row's action and returns a
  `Bundle` with `ok` (boolean) and an optional `message` to show. Only offer actions that are safe
  to run from one tap, like locking (never unlocking).
- **Changes:** call `notifyChange(content://<authority>/signals, null)` whenever a value changes.
  The launcher also reads again every 30 seconds while Home is visible.
- **Who may read:** each provider answers only `dev.bags156.launcher` signed with the launcher's
  key (SHA-256 `ae894c0cd278367179951167c2ac022e83fe1be3b76427b9867e038b45199259`), and returns
  nothing to anyone else. Declare `<queries><package android:name="dev.bags156.launcher" /></queries>`
  so the check can see the launcher.
- **Launcher side:** add the app to `Signals.SOURCES` (data/Signals.kt) and its authority to the
  `<queries>` in the manifest.

## Making room

While the mug is connected, the launcher hides Hyundai Lock's weather and shows the mug in its
place, so the strip keeps six values. The weather returns when the mug disconnects
(`Signals.YIELDS`).
