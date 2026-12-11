# PenDock roadmap

## Verify on tablets first

| Priority | Work | Done when |
| --- | --- | --- |
| 1 | Xennotes scroll on a 13.1-inch tablet | Verify two-touch panning in portrait and landscape, with handwriting, keyboard, and split-screen. The page moves in both directions with stable zoom and no added ink. Record the Android and Xennotes versions. |
| 2 | Position and pen palette | Verify drag, idle collapse, screen sleep, service restart, and app switching. Confirm Red and Yellow still choose their own mapped swatches after an update and profile import. |
| 3 | Overlay interaction and performance | Check TalkBack, large system fonts, tight panes, and tool reordering. Capture frame timing for handle dragging and color swiping at the tablet’s highest display refresh rate. Measure the service’s PSS and battery impact using the device procedure. |

[Device checklist](device-verification.md)

## Features to consider after verification

- **Mapping checks.** Show which mappings match the current pane and add a quick retest when a notes app moves its toolbar. Start here for Xennotes since a layout change can affect both Undo and colors.
- **Scroll distance.** Add Short, Medium, and Long steps per app after comparing two-touch panning on the tablet with a physical swipe.
- **Palette presets.** Save named sets of swatches and bring a favorite set to the front of the wheel. A later version can support apps that open swatches in a separate panel.
- **Portrait and landscape positions.** Build on the mini handle’s per-app placement with an optional position for each orientation.
