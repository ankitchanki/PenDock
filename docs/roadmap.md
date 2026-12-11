# PenDock roadmap

## Verify on tablets first

| Priority | Work | Done when |
| --- | --- | --- |
| 1 | Xennotes scroll on a 13.1-inch tablet | Verify two-touch panning in portrait and landscape, with handwriting, keyboard, and split-screen. The page moves in both directions with stable zoom and no added ink. Record the Android and Xennotes versions. |
| 2 | Position and pen palette | Verify drag, idle collapse, screen sleep, service restart, and app switching. Confirm Red and Yellow still choose their own mapped swatches after an update and profile import. |
| 3 | Overlay interaction and performance | Check TalkBack, large system fonts, tight panes, and tool reordering. Measure the accessibility service’s PSS and battery impact using the existing device procedure. |

[Device checklist](device-verification.md)

## Features to consider after verification

- **Per-app and orientation placement.** Offer separate saved locations when portrait and landscape need different reach positions. Keep a shared location as the default.
- **Scroll distance.** Add short and long steps per app if tested defaults feel too small on large pages. Keep two-touch panning as an explicit choice for apps that use it.
- **Palette shortcuts.** Allow user-named swatches and an optional sequence for apps that open their palette in a separate panel. Start with a visible pen button and visible swatches so each mapping can be tested independently.
- **Mapping checks.** Show which mappings match the current window size. Re-test after a notes app changes its toolbar layout.
