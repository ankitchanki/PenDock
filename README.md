# PenDock

PenDock is an offline Android stylus toolbar for tablets. The launcher icon uses the 2C Vertical Dock design. The edge pill opens a floating toolbar based on the focused app. The Pen Detection Wizard verifies whether Android delivers your stylus button to the service. The Mapper captures app controls and saves them in per-app profiles.

## Build

Use JDK 17 or newer and the Android SDK Platform 37. The wrapper pins Gradle 9.6.0 and verifies its SHA-256 checksum. AGP 9.5.0 supplies built-in Kotlin 2.2.10. The version catalog pins Compose BOM 2025.06.01 for the profiles screen. BOM 2026.12.00 requires a newer compile SDK. The service continues to use Android Views and has no Compose dependency. Profiles use Kotlin serialization 1.9.0 and AndroidX multiprocess DataStore 1.2.1. The app supports Android 10 (API 29) and targets Android 17 (API 37).

| Module | Responsibility |
| --- | --- |
| `app` | Application manifest, launcher icon, package visibility, and permission-removal guards |
| `core` | Android-free gesture recognition, target geometry, and input contracts |
| `service` | Input probe, action resolution, floating controls, and the Mapper inside the system-bound `:service` process |
| `storage` | Validated profile transactions and change notifications across the two processes |
| `ui` | Disclosure, system Accessibility settings entry, detection wizard, and Compose profiles in `:ui` |

Run `./gradlew :core:testDebugUnitTest :service:testDebugUnitTest :app:assembleDebug :app:lintDebug`. The installable debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. Install it on a connected tablet with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Accessibility service configuration

| Attribute | Reason |
| --- | --- |
| `accessibilityEventTypes="typeWindowStateChanged"` | Tracks the foreground app from window-state metadata. While a targeted toolbar is visible, it also listens for bounds changes in that window. |
| `accessibilityFeedbackType="feedbackGeneric"` | Describes visual feedback without announcing spoken feedback. |
| `accessibilityFlags="flagRetrieveInteractiveWindows\|flagReportViewIds"` | Enables action-time window lookup in split-screen and view-ID selectors. |
| `canRetrieveWindowContent="true"` | Permits action-time reads of the target app’s UI tree for action resolution. |
| `canPerformGestures="true"` | Permits mapped taps and swipes. |
| `canRequestFilterKeyEvents="true"` | Allows the runtime key filter during a wizard trial or after a verified T2 result. |
| `description` | Explains the service purpose and describes this build. |
| `isAccessibilityTool="false"` | Identifies PenDock as a productivity utility. Android recognizes this declaration from API 31. |
| `notificationTimeout="100"` | Sets a 100 ms timeout for coalescing repeated events of the same type. |
| `settingsActivity` | Gives Android Accessibility settings a route back to the PenDock disclosure and setup. |

Android binds the exported service through `android.permission.BIND_ACCESSIBILITY_SERVICE`. This is a permission required of the binding process, not a permission requested by PenDock.

## Verify permissions
System auto backup is disabled. Android 12 and newer also receive explicit cloud backup and device transfer exclusions. Profile import and export use only the document selected through Android’s Storage Access Framework.

In Android Studio, select the release variant and open the app manifest’s **Merged Manifest** tab. Confirm that the four removal markers for `INTERNET` and `ACCESS_NETWORK_STATE` (regular and SDK-23 declarations) leave no requested network permissions. For the packaged APK, run `apkanalyzer manifest permissions <apk>` or `aapt dump permissions <apk>`. Expect no network, storage, overlay, or package-wide visibility permissions. AndroidX may add an app-scoped signature permission for its private receivers. Check the merged manifest for the launcher-intent package visibility query and the separated activity and service processes.

## Pen detection and gestures

Open **Pen Detection Wizard**. In each hover, contact, and away trial, try the primary button in the test area. With the service enabled on API 34+, switch to another app, repeat the press and release, and return to the wizard before advancing. It reports local motion separately from service key pairs. A complete key pair while another app is in front verifies T2. Otherwise the wizard saves T3. T3 uses the draggable edge pill. The pill is also available when T2 is active. Test again after changing the pen, tablet firmware, or OEM button settings.

The wizard uses ordered broadcasts addressed to an explicit, non-exported receiver. A binder owned by `:ui` lets the service end an abandoned probe when that process dies. Only the verified tier is stored in service-owned preferences. Raw samples stay in memory. App profiles are stored separately using multiprocess DataStore.

**Gesture state diagram**

- Idle → Pressed on down. A down inside the pending tap gap also returns Waiting → Pressed.
- Pressed → Waiting on a short release, counting the tap. Instant single emits immediately and returns to Idle.
- Pressed → Held at 350 ms, clearing pending taps and emitting Hold start. Held → Idle on release, emitting Hold end.
- Waiting → Idle when the 300 ms gap expires, emitting single, double, triple, or the configured 4+ result. When an event and a deadline have the same timestamp, the deadline wins.
- Matching edges from the key and motion paths are deduplicated within 30 ms. The scheduler maintains one pending Handler wakeup for the nearest gesture or action deadline.

A single tap toggles the toolbar. Double defaults to Undo, triple defaults to Lasso, and a hold cancels the pending sequence and hides the toolbar. With TalkBack, activating the edge pill directly toggles the toolbar. Its scroll actions move it along the current edge. The runtime supports per-app action overrides and an opt-in key ownership hook. This build forwards stylus keys unless the profile explicitly enables key ownership for the app.

## Action targeting

Resolve global actions and media keys through Android. Other actions validate the focused or active app window on the built-in display at execution time. For a mapped tool, search the target’s nodes by resource ID, localized content description, then localized label. If a usable control is absent, try the appropriate anchor-based coordinate, then a supplied macro. Scroll starts with the largest visible eligible scrollable node and can fall back to a swipe. Seeking is best-effort and requires a mapped double-tap. Nodes and labels are discarded after each action.

Coordinates use window bounds, signed dp offsets, orientation and width buckets, and a percentage fallback. API 30+ uses window regions and system-bar/cutout insets. API 29 uses window rectangles and excludes covering windows. A stale or obstructed coordinate aborts. Dispatch temporarily makes the PenDock windows untouchable and restores touch handling on callback, cancellation, or timeout. The timeout cannot preempt synchronous Android calls or retract an already submitted gesture.

| Platform or phase boundary | Behavior |
| --- | --- |
| Pass-through stylus motion | The observe-only setter is outside the public SDK. PenDock never subscribes to consuming stylus or touchscreen streams. T1 and live hover targeting are unavailable. Ripple feedback originates at the edge pill for both supported tiers. |
| Stylus key delivery | AOSP and OEM policy can intercept the key. Only a complete cross-app pair enables T2. Local input is evidence for the wizard display only. |
| Action completion | Media dispatch, a successful node call, or a gesture callback can report acceptance. They cannot prove an app changed state. Ambiguous timeout stops a macro without a retry. |
| Profiles and Mapper | A tool that needs a mapping opens its profile from the overlay hint. Mapper capture stores an anchored position and, when available, the app’s resource ID. |
| Interaction fade | Android reports only a first outside touch. PenDock dims the toolbar to 20% opacity and restores it 1.5 seconds after the last cue. A continuous stroke can outlast this fade. |

## Floating controls

- Drag the edge pill to any screen edge. PenDock saves the edge and the fraction along it, then positions it within the available display on rotation. The launcher icon remains the 2C Vertical Dock.
- In Notes mode the horizontal toolbar offers Undo, Redo, Pen options, Highlighter, and Lasso. Pen options open a second strip or replace the primary strip in a short pane. The strip contains Select pen, three ink colors, and two widths.
- Browser mode uses a vertical dock on the focused window’s right side with Back, Forward, Reload, New tab, and Scroll down. Reading and media mode has Highlight, Screenshot, Play/Pause, and best-effort seek. Other apps show only the edge pill until opened, when they offer Back and Screenshot.
- Open toolbars stay inside the target pane and reflow on its bounds changes. Narrow strips can scroll. Switching the target window closes the toolbar. The edge pill is hidden while using PenDock’s own screens, during a detection probe, or while the display is locked or asleep.
- The service owns every window. It uses Canvas-drawn capsule backgrounds, vector symbols, and 48 dp buttons with accessibility names. A 300 ms ripple acknowledges a toggle or an action result. Android’s outside-touch signal drives the fade without subscribing to any global touch source.

## Mapper and profiles

1. Open **App profiles and Mapper**, pick an installed app and an action, and choose the window scope. The app picker uses the manifest’s launcher intent query. For tools with no mapping, the overlay hint opens the corresponding profile.
2. Select **Open Mapper**. The settings process asks the service to arm the Mapper through an explicit, non-exported ordered broadcast. It starts the selected launcher activity after acknowledgement. The service adds the crosshair only after verifying the focused app window.
3. Drag the crosshair onto the control. Choose an anchor if needed. **Test tap** dispatches one touch to the captured position after rechecking the target and disabling touch on PenDock’s overlay windows for that gesture. **Save** commits the capture without dispatching a tap. If the test opens another window in the same app, save the original capture or cancel. Switching apps cancels the session.
4. Adjust the app’s mode, gestures and optional key ownership in the profile. An action can have an optional user-authored selector, per-window captures and an ordered macro fallback with up to eight steps.

The normal action resolver matches the exact orientation and width bucket, the same orientation at any width, then the all-window mapping. A capture includes the anchor, signed dp offsets, percentage fallback, and any matching qualified resource ID. Mapper hit-testing reads node bounds and resource IDs only. User-entered control labels can serve as selectors. The Mapper never copies live labels or descriptions into a profile.

The settings and service processes use one DataStore instance each for the same file. Readers observe committed changes across processes. Save compares the session’s original action plan to the current one so a concurrent edit cannot be overwritten silently.

### JSON import and export

Use **Import JSON** and **Export JSON** in app profiles to choose a document through Android’s picker. Import previews the packages and action count before applying changes. Merge preserves other apps and replaces matching action plans. Replace uses the imported set as the complete profile list. Both operations write atomically. The schema rejects unsupported versions, invalid UTF-8, unknown actions or fields, out-of-range values, duplicate apps or window variants, and files larger than 1 MB. The encoded result must also fit within 1 MB.

```json
{
  "schemaVersion": 1,
  "appVersion": "0.1.0",
  "profiles": [
    {
      "package": "example.notes",
      "mode": "NOTES",
      "actions": {
        "UNDO": {
          "direct": {
            "coordinates": [
              {
                "match": { "orientation": "LANDSCAPE", "bucket": "EXPANDED" },
                "target": {
                  "anchor": "TOP_RIGHT",
                  "offsetXdp": -96,
                  "offsetYdp": 24,
                  "xPct": 0.9,
                  "yPct": 0.08
                },
                "viewId": "example.notes:id/undo"
              }
            ]
          }
        }
      }
    }
  ]
}
```

## Setup checks

| Check | Galaxy Tab S with One UI | Non-Samsung Android tablet |
| --- | --- | --- |
| Disclosure and settings | Open PenDock, read the disclosure, and open Accessibility settings. Turn PenDock on, return, and verify the enabled state. Turn it off and verify the off state. | Repeat, checking the OEM’s installed or downloaded Accessibility apps section. |
| Sideloaded build | If Android blocks enablement, verify the documented restricted-settings path for the trusted test APK. Check the One UI help text. | Repeat where restricted settings apply. On Xiaomi, check that the help names Autostart without assuming that the option exists. |
| Pen detection and drawing | Run hover, contact, and away trials in both PenDock and another app. If Air Command intercepts the key, retest with any available One UI setting. Check that normal drawing and holds still behave as before. | Repeat with the tablet’s native pen. Confirm that local stylus samples alone leave T3 active. |
| Rotation and split-screen | Open the wizard in portrait and landscape. Put Notes and the wizard side by side, change focus, resize the divider, and complete the trial. Check that switching panes does not count one press twice. | Repeat with a notes app and the wizard in both orientations. Check larger system text and TalkBack, then relaunch the service and verify that the selected tier survives. |

Check that a single tap opens the toolbar and that a hold closes it. Drag the pill, restart the service, and confirm the saved edge and fraction. Check that tapping outside dims it and the opacity returns after about 1.5 seconds. With TalkBack, check that each tool is announced by name. Use the Mapper on each tablet in portrait and landscape, with both full-screen and resized split-screen windows. Test a control, save it, reopen the toolbar, and confirm the action resolves in the intended app. Export the profiles, preview an import, and test both Merge and Replace. See [device and release verification](docs/device-verification.md) for the hardening checklist and exact memory and battery measurement commands.

## UI previews

The [SVG previews](docs/ui/) show setup, pen detection, profiles, Mapper, and toolbar states. They are vector mockups based on the current UI. Android’s document picker and the illustrated target apps are representative.

## Distribution

Source is licensed under Apache-2.0. GitHub Releases and F-Droid are the intended distribution channels. Google Play distribution would require a separate AccessibilityService policy review and declaration.

Platform references [AccessibilityService APIs](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService), [Accessibility window bounds](https://developer.android.com/reference/android/view/accessibility/AccessibilityWindowInfo), [AccessibilityService configuration](https://developer.android.com/reference/android/accessibilityservice/AccessibilityServiceInfo), [Accessibility settings intent](https://developer.android.com/reference/android/provider/Settings#ACTION_ACCESSIBILITY_SETTINGS), [restricted settings](https://support.google.com/android/answer/12623953), [manifest merger](https://developer.android.com/build/manage-manifests), [multiprocess DataStore](https://developer.android.com/topic/libraries/architecture/datastore#use-datastore-in-multiprocess-code), [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files), and [Google Play AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491).
