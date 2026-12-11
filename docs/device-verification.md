# Device and release verification

Run the same checks on a Galaxy Tab S with One UI and a non-Samsung tablet with its native pen. Record the tablet model, Android version, build fingerprint, PenDock version, and whether the wizard verified T2 or T3. Use the built-in display.

| Check | Expected behavior |
| --- | --- |
| Rotate after the first tap, during a hold, and before the second tap in a sequence | The earlier gesture is discarded. No delayed tool action runs in the new orientation. The dock returns to its saved edge and relative position. |
| Resize split-screen while the toolbar is open, while a tap is pending, and during a Mapper test | The toolbar stays in its pane. A pending tap tied to the resized window is discarded. A dispatched touch loses its completion state if the geometry changes. Recheck the intended control before saving a tested mapping. |
| Disable and re-enable the Accessibility service, then kill the debug service process and let Android rebind | The dock position, confirmed tier, and committed profiles survive. An unfinished tap, probe, gesture or Mapper session stays cleared. If the OS leaves the service disabled, open Android Accessibility settings and re-enable it. |
| Turn the screen off mid-gesture and unlock | Locking removes PenDock windows and queued actions. A new unlocked interaction can open the dock. Confirm the app receives matched hardware key events according to its ownership setting. |
| Open a test activity that sets `FLAG_SECURE`, then invoke Screenshot | Android retains control of the screenshot. Depending on the OS, it may refuse the screenshot or omit protected pixels. No screenshot API or capture capability is added by PenDock. Check that missing window/root data fails closed and that sensitive or password nodes are skipped for selector actions. |
| Install a signed build of the R8 release variant and repeat the setup and Mapper tests | The service status updates, the private receivers respond, profiles open and save, and JSON round-trips through the document picker. Repeat in portrait and landscape, including with two panes. |
| Select one app, switch to an unselected app, then focus each pane in split-screen | The pill and toolbar follow the selection, including after restart and when the keyboard opens. The pen key passes through in the unselected app. |
| Open Xennotes on a 13-inch-class tablet and select **Scroll → 2 fingers** | Check both arrows while the pen is away and again while using the notes workflow. Confirm that the page pans with parallel contacts, the zoom stays stable, and the canvas gains no ink. Compare with a physical two-finger swipe. Repeat with the keyboard visible and in split-screen. |
| Map the pen tool, Red and Yellow from the dock | Capture each button individually in the app’s toolbar. Select the pen, then tap each shortcut and write a test stroke. Add a swatch next to Undo, reorder it and reopen the app. Check that a different app keeps its own palette and toolbar. |
| On Android 17 / One UI 9, rerun detection and hover the pinned handle with a pen tip, eraser (if present), and mouse | Both pen ends should open the wheel; mouse hover should not. Switch apps during the hover delay and check for a stale opening. Only a complete cross-app primary key pair should enable T2. If One UI intercepts the button, test the T3 edge pill. |
| Open and pin the pen wheel, then drag its handle to each edge | Check the opening rotation, pen in the center, and lower controls. Map six colors, swipe both ways around the arc, then select a swatch and check the native color and ring. The edge handle remains after the main dock idles. Tap and hover over it separately. Check the saved edge after restart, tight panes with the keyboard, and visibility after switching apps or locking the dock. |
| Open, collapse and immediately reopen the wheel; repeat with system animations disabled | The wheel approaches from its handle, the grip settles on release, and the first collapse never closes the reopened wheel. The closing wheel is not touchable. Rotate while holding a pinned grip: it must return to its normal size. With animations off, open, close and color settling are immediate. |
| Drag the center pen, then minimize the main toolbar | A short tap selects the mapped pen. Dragging moves the full wheel without running the pen action. Releasing near an edge docks it and releasing in the middle leaves it floating. Minimize the main toolbar manually and repeat with idle collapse. The open wheel stays active while writing and still selects mapped swatches. Collapse the wheel separately and restore each surface in either order. |
| Drag the collapsed mini pen in two apps and test the position lock | The handle follows the pointer inside the pane and only snaps when released near an edge. Leave one handle floating and dock the other. Switch apps, rotate, and restart the service. The saved locations remain independent. Enable **Prevent accidental dragging** and check that a tap still opens the wheel. |
| Add Lasso and Screenshot, then hold a tool grip and drag it past the visible rows | The editor scrolls as the pointer approaches its ends. Release while the list is still scrolling. Check that the tool stays on the release row, then verify the order in the toolbar and wheel’s Tools list. Move Lasso and Screenshot into the first two action positions and check the quick slots. Restore each shortcut and test a cancelled drag. |
| Tap the left icon of a Tools row and then its text; repeat with a long press on Lasso | Either tap runs the same action exactly once. Either long press opens the same mapper without activating Lasso. |
| Map Lasso and tap Test tap with the keyboard shown, then repeat in split-screen and with large text | The Mapper panel starts at the upper right and clears the crosshair as it moves along the top. Cancel, Test tap, and Save remain visible after short and long test messages. In a short pane, drag the marker again after Test tap and scroll the result without moving the action row. Save the tested point and repeat from the wheel’s Tools list with the main toolbar collapsed. |
| Drag the dock away from the edge and wait for fade and collapse | The three dots appear in the same location. Reopen it, switch apps, restart the service, and rotate. It restores from its saved position, clamped to the focused pane above any keyboard. |
| In Samsung Notes, set hold release to Undo and triple tap to Redo | Run the wizard first. With verified T2 and key ownership, check both actions and watch for the OEM eraser. If the device routes the button elsewhere, repeat with edge-pill gestures. Map each control if needed, including in the other orientation. |
| Capture Undo and Redo in a note with an edit history | In the Mapper, test each captured point and save it. Verify toolbar and bound pen actions hit each saved control, including controls with a shared view ID. Repeat with the keyboard showing. |
| Test an Undo or Redo capture with the crosshair over the button | The Mapper hides during the test and returns afterward. Check that a single button at the point can receive a control click and a canvas-only or overlapping control can receive a screen tap. Cover the point with another window and verify that the test stops. |
| Hold Undo and Redo on the floating and edge docks | A short press runs the action. A hold opens its mapping menu without running the action. Test each capture and save it in the open note. The toolbar restores its previous position on Save or Cancel. Verify the lock blocks this gesture. |
| Start mapping from the dock and then open another app | Mapper closes. The original toolbar returns on Save or Cancel only while its original app window is still focused. Repeat with a keyboard open and both sides of split-screen. |
| Drag the toolbar grip across the pane and drop it near an edge | The toolbar turns horizontal while floating and vertical when docked. Reopen it and check the saved position. Check that Scroll opens its own vertical panel and that the toolbar and panel stay above the keyboard. |
| Lock the floating toolbar while typing | Tapping the muted tool area passes through to the underlying app. Brief taps on the padlock keep the toolbar locked. Holding the padlock enables the controls again. |
| Open floating settings, select each edge, and wait for the selected idle delay | Timed fade and three-dot collapse work independently. Touch restores the full handle and opens the toolbar. Check that the setting and edge survive a restart. |
| Open diagnostics with the service enabled and disabled, then use the finger and pen test pad | The status and counts match the test. Review a report and cancel, then reopen and share it to an app of your choice. |

If split-screen resize changes the focused pane, switch back and confirm that the existing orientation and width bucket rules select the intended mapping. On One UI, also test Air Command’s effect on T2. On the non-Samsung tablet, repeat with the system’s three-button or gesture navigation and native stylus settings as available.

On a dedicated test device with the debug APK, open a third-party app with the PenDock dock visible, start a gesture, then run:

```sh
adb shell 'pid=$(pidof com.pendock.app:service); [ -z "$pid" ] || run-as com.pendock.app kill -9 "$pid"'
adb shell pidof com.pendock.app:service
```

Observe the next PID after Android rebinds, or re-enable the service in Settings if required. A release APK normally disallows `run-as`. Use the Settings enable/disable cycle for that variant. If Android force-stops PenDock, open it and re-enable accessibility as needed.

## Secure surfaces and timing limits

| Platform behavior | PenDock behavior |
| --- | --- |
| Public accessibility window metadata does not expose the target app’s `FLAG_SECURE` bit. It protects screen capture and is separate from accessibility node sensitivity. | PenDock delegates Screenshot to Android’s global action. It does not read protected pixels or try a screenshot as a probe. If Android exposes a secure window’s ordinary controls, normal targeting rules still apply. Android 14+ accessibility-sensitive nodes are excluded. |
| Android does not offer a public cancel handle for an already dispatched accessibility gesture. | PenDock discards stale callbacks, restores overlay touch handling, and stops pending work. Android may still finish a touch it already accepted. |

## Service memory

Test a signed release build on both tablets. Enable the service, finish setup, leave the dock visible above another app, and exit the profiles screen. Leave the device unlocked and idle for five minutes. Confirm the process name before sampling:

```sh
adb shell 'pidof com.pendock.app:service; pidof com.pendock.app:ui'
adb shell dumpsys meminfo com.pendock.app:service
```

Record `TOTAL PSS` (kB) and whether `:ui` is still cached. Take three samples one minute apart, including each sample’s PID, and compare the median and maximum with **30,720 kB** (30 MiB). Repeat after opening and closing the toolbar and Mapper, then allowing the same five-minute settle time. Run `adb shell dumpsys meminfo com.pendock.app:ui` separately if investigating UI memory. Do not add its PSS to the service’s target. Runtime, OEM firmware, and display resources can push service PSS above the target even with Compose absent from that process. Record the measured result for each device.

## Battery

Use wireless ADB for unplugged samples, or collect the report after the interval on a dedicated tablet. Keep brightness, radio settings, screen state, and the workload the same for the enabled and disabled runs. Take a 30–60 minute idle sample and a separate sample with a fixed sequence of toolbar opens and mapped actions. Disable the service through Settings for the baseline.

Capture a fresh report for each run:

```sh
adb shell dumpsys battery
adb shell dumpsys batterystats --reset
# Disconnect the charger and perform the measured interval.
adb shell dumpsys batterystats --charged com.pendock.app > pendock-battery-report.txt
adb shell dumpsys battery
```

Use `--reset` only on a dedicated test device because it resets the device’s battery accounting. Run each scenario twice. Compare the app UID’s CPU time and wake locks, overall discharge, and elapsed time. Android battery attribution aggregates processes under the app UID, so keep the profile UI closed during service-only samples. Treat low or unchanged coarse battery percentages as inconclusive. For a short interaction trace use System Tracing or Perfetto to compare CPU and wakeups. [Android dumpsys](https://developer.android.com/tools/dumpsys) · [System tracing](https://developer.android.com/topic/performance/tracing)
