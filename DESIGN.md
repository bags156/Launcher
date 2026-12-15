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
   Back previews closing it, and the home screen sinks and blurs behind it.
4. **Black is the material.** OLED black, depth from tone (#0D0D0D cards, #1F1F1F hairlines) and
   never from shadows. One accent, used sparingly: selections, dots, the minutes on the stacked
   clock.
5. **Type leads.** Inter with tabular figures, a big extra-light clock, small spaced capitals for
   labels. Icons are line drawings at the text's stroke weight.
6. **Search is the fastest path.** Keyboard up on open, Enter opens the top match, and search
   reaches past apps to everything on the phone (Kvaesitso).
7. **Private by construction.** No INTERNET permission. Anything online is handed to the browser.
8. **Haptics confirm, never decorate.** A tick per letter on the scrubber and per reorder, a
   threshold bump when a swipe commits.

## Tokens

| Token | Value |
|---|---|
| Background | #000000 |
| Card | #0D0D0D, 1 px #1F1F1F, 24 dp corners |
| Glass card (photo backgrounds) | #0A0A0A at 75%, 1 px white at 8% |
| Text | #F2F2F2 / #D6D6D6 / #9A9A9A |
| Accent (default) | #8AB4FF |
| Spatial spring | damping 0.86, stiffness 420 |
| Fade spring | critically damped, stiffness 1200 |
| Press | scale to 0.92 on a stiff spring, back with a slight bounce |

## Layout

- Home: header (mode chip), blocks in a two-column flow, dock. Blocks are direct children of one
  layout so they keep identity and slide on a spring when reordered.
- Drawer: search field, filters while typing, then Frequent and A to Z with a letter scrubber.
  Work and private profiles get their own sections.
- Pages slide in from the right; sheets rise from the bottom.
