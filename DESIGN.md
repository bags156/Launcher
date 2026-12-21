# Design

What the research behind this launcher settled on, so later changes keep the same feel.

## Principles

1. **Instant beats impressive.** ColorOS stops third-party launchers in the background, and users
   see a blank home screen after swiping home. So the last app list and icons are kept on disk and
   drawn first; fresh data arrives a moment later. Nothing slow runs before the first frame.
2. **Few settings, all of them good.** Niagara's rule: every option has to look right in every
   combination. Prefer one well-chosen default to three toggles.
3. **Motion is physical.** Springs, not durations (Material 3 Expressive): spatial springs for
   movement, stiff critically damped springs for fades, a small overshoot only where something
   lands under your finger. Gestures drive animations directly: the drawer follows your thumb,
   Back previews closing it, and the home screen sinks and fades behind it. Coming back from an
   app, the home screen settles in.
4. **Black or glass.** On pure black, depth comes from tone (#0D0D0D cards, #1F1F1F hairlines),
   never shadows. Over your photo, every surface is frosted glass: a small pre-blurred copy of the
   photo drawn behind it, a dark tint and a light top edge, so it costs nothing per frame. Text on
   a photo gets a soft shadow. One accent, used sparingly, taken from the photo when there is one.
5. **One bold thing: the glass clock.** The time is set in Bricolage Grotesque, narrow and extra
   bold, and every letter is a window of frosted glass cut from your photo: brightened, one tone
   across the whole time with a little of the photo showing through, lit from above, a thin light
   edge, a soft shadow beneath. Everything around it stays quiet. Bricolage
   (600 and 300) also carries page titles, the date, the minimal look and the drawer's index
   letters; Inter carries everyday text. Section names are sentence case, never spaced capitals.
   Icons are line drawings at the text's stroke weight.
6. **Search is the fastest path.** The search bar under your apps opens the drawer with the keyboard;
   a swipe opens it to browse. The field sits at the bottom, under the thumb. Enter opens the top
   match, and search reaches past apps to everything on the phone (Kvaesitso).
7. **Private by construction.** No INTERNET permission. Anything online is handed to the browser.
8. **Haptics confirm, never decorate.** A tick per letter on the scrubber and per reorder, a
   threshold bump when a swipe commits.

## Tokens

| Token | Value |
|---|---|
| Background | #000000 |
| Card | #0D0D0D, 1 px #1F1F1F, 24 dp corners |
| Glass (photo backgrounds) | frosted photo (1/12 size, 3 box-blur passes, saturation 1.35; once a surface is still, blurred from its own area only), black at 12% + dim × 45%, white frost up to 24% over dark areas, white 5%, 1 px edge white 24% → 6% |
| Icons | one shape for all (round by default); icons that can't be reshaped are cut if they fill their square, else on a white tile at 68% |
| Text | #F2F2F2 / #D6D6D6 / #9A9A9A |
| Accent (default) | #8AB4FF |
| Spatial spring | damping 0.86, stiffness 420 |
| Fade spring | critically damped, stiffness 1200 |
| Press | scale to 0.92 on a stiff spring, back with a slight bounce |

## Layout

- Home: header (mode chip), blocks in a two-column flow, open space, then the app rows (pinned,
  then most used) and the search bar. The most-used row is one row of pages: a sideways swipe on
  it flips to the next apps (the page follows the thumb a little, then slides), small dots show
  where you are, and it is back on the first page each time you come home. After Do Not Disturb,
  a glass card above the rows sums up what came in.
- Pause: pure black with one breathing circle (4 s in, 4 s out) around the app's icon. "Not now"
  is the primary button; "Open" stays quiet until the countdown ends. Blocks are direct children of one layout so they keep
  identity and slide on a spring when reordered. Things you look at sit high; things you tap sit
  in the bottom third, where the thumb is.
- Minimal (any mode can be; Quiet is, with Do Not Disturb): black, a 92 dp extra-light clock, the
  date, and pinned apps as 28 sp names near the bottom. The full and minimal homes cross-fade; the
  photo fades out over 900 ms; names rise in one after another. Long-press arranges it like the
  full home: names drag to a new place, a minus removes one, the edit bar adds apps. Quiet keeps
  its own short list.
- Drawer: search field at the bottom, filters while typing; otherwise tag chips, a page of
  favorites (separate from the home rows, auto-filled with often-used apps not already on home),
  then A to Z with a letter scrubber that jumps past the favorites.
  Work and private profiles get their own sections.
- Pages slide in from the right; sheets rise from the bottom.
