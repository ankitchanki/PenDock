# PenDock

<img src="docs/ui/14-launcher-icon.svg" alt="PenDock 2C Vertical Dock launcher icon" width="112">

PenDock is an offline stylus toolbar for Android tablets. Open it from the edge pill or a verified pen button. Choose where it appears, map the focused app’s controls, and change dock settings without leaving that app.

## UI previews

These editable SVG mockups show PenDock’s own interface. The underlying apps and Android’s document picker are illustrated examples.

### Setup and pen detection

<p>
  <img src="docs/ui/01-setup.svg" width="44%" alt="PenDock setup and Accessibility permission">
  <img src="docs/ui/02-pen-detection.svg" width="44%" alt="Pen Detection Wizard and test area">
</p>

### Selected apps and stylus shortcuts

<p>
  <img src="docs/ui/03-app-profiles.svg" width="44%" alt="Selected-app visibility switches">
  <img src="docs/ui/04-profile-settings.svg" width="44%" alt="Samsung Notes profile with Undo on hold and Redo on triple tap">
</p>

### Notes tools and scrolling while typing

<img src="docs/ui/17-scroll-typing.svg" width="860" alt="Notes editor with the keyboard open and Scroll up and Scroll down controls">

<img src="docs/ui/08-notes-toolbar.svg" width="860" alt="Notes dock with Undo, Redo, scrolling and pen options">

### Floating settings and minimized pill

<img src="docs/ui/15-floating-settings.svg" width="860" alt="Floating settings for screen edge, idle delay, fade, three dots and swipe fallback">

<img src="docs/ui/12-idle-pill.svg" width="860" alt="Three-dot pill faded at the screen edge">

### Browser and reading tools

<img src="docs/ui/10-browser-dock.svg" width="860" alt="Browser with a vertical dock and two scroll directions">

<img src="docs/ui/11-reading-media.svg" width="860" alt="Reading and media toolbar with Scroll, Highlight and playback controls">

### Mapper and profile files

<img src="docs/ui/09-mapper.svg" width="860" alt="Mapper crosshair on a Notes control">

<p>
  <img src="docs/ui/05-action-mapping.svg" width="44%" alt="Action mapping and macro editor">
  <img src="docs/ui/06-control-selector.svg" width="44%" alt="Control selector dialog">
</p>

<p>
  <img src="docs/ui/07-import-preview.svg" width="44%" alt="Profile import and merge preview">
  <img src="docs/ui/13-document-picker.svg" width="44%" alt="Android document picker">
</p>

### Troubleshooting and bug reports

<p>
  <img src="docs/ui/16-diagnostics.svg" width="44%" alt="Diagnostics with service status and touch pad">
  <img src="docs/ui/18-report-preview.svg" width="44%" alt="Bug report preview before sharing">
</p>

## Using PenDock

1. Enable PenDock in Android Accessibility settings. Open **App profiles and Mapper** and turn on **Show dock only in selected apps** if you want an allowlist. Mark each app that should show the pill, toolbar and pen shortcuts. Return to a selected app to use the dock. Changes sync through on-device storage. For split-screen, the focused pane determines visibility.
2. Tap **Scroll up** or **Scroll down** for a short step. Hold for repeated small steps on Android 15 or later when the target exposes granular accessibility scrolling. While holding, slide up or down to choose the scroll direction, and lift to stop. Other apps can use a short swipe on release. In Notes mode, enable **Allow short swipes in notes apps** in floating settings if finger swipes scroll your note. Apps that interpret finger swipes as ink can draw from that fallback.
3. In a **Samsung Notes** profile, set **Hold and release** to Undo or Redo and set a tap gesture for the other action. PenDock tries the visible English Undo and Redo controls in Samsung Notes. Use **Mapper** if the controls use another language, are hidden, or are unavailable to Accessibility. For the physical S Pen button, first run the wizard. Enable **PenDock owns the stylus button** to consume a verified cross-app button pair in Samsung Notes. OEM routing such as Air Command or a native eraser can take input before PenDock receives it. The edge pill supports the same configurable gestures when the hardware key is unavailable.
4. Drag the pill to the top, bottom, left or right edge. Open **Dock settings** from the toolbar to snap to an edge, pick 6, 12 or 25 seconds of idle time, fade the pill, or minimize the toolbar to three dots. The faded handle keeps its touch area. Tap to wake it and reopen the toolbar.
5. Open **Troubleshoot and report a bug** from setup or the floating settings. Try both finger and pen taps on the test pad. Review the Accessibility connection, detection tier, recent counts for the current service session, selected-app count, and last action result. Preview your report and choose where to share it. PenDock builds the report locally and includes your reproduction steps only when you enter them. [PenDock issues](https://github.com/ankitchanki/PenDock/issues)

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
| `accessibilityEventTypes="typeWindowStateChanged"` | Tracks the foreground app from window-state metadata. The service also subscribes to window changes while docking controls are visible or when per-app visibility, Mapper or an action needs them. |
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

A single tap toggles the toolbar. Double defaults to Undo and triple defaults to Lasso. A hold cancels the pending sequence and hides the toolbar. Profiles can bind an action to hold release. With TalkBack, activating the edge pill directly toggles the toolbar. Its scroll actions move it along the current edge. The runtime supports per-app action overrides and an opt-in key ownership hook. This build forwards stylus keys unless the profile explicitly enables key ownership for the app.

## Action targeting

Resolve global actions and media keys through Android. Other actions validate the focused or active app window on the built-in display at execution time. For a mapped tool, search the target’s nodes by resource ID, localized content description, then localized label. If a usable control is absent, try the appropriate anchor-based coordinate, then a supplied macro. Scroll uses a visible eligible scrollable node. Granular controls use short steps when the node supports them, and can fall back to a short swipe within the uncovered target region. The dock avoids the reported keyboard bounds. Seeking is best-effort and requires a mapped double-tap. Nodes and labels are discarded after each action.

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
- Every toolbar offers Dock settings and Scroll up and down. The Notes strip adds Undo, Redo, Pen options, Highlighter, and Lasso. Pen options open a second strip or replace the tools in a short pane and offer Select pen, three ink colors and two widths.
- Browser mode uses a vertical dock with Back, Forward, Reload and New tab. Reading and media mode has Highlight, Screenshot, Play/Pause and best-effort seek. The general toolbar also offers Back and Screenshot.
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

Use **Import JSON** and **Export JSON** in app profiles to choose a document through Android’s picker. Import previews the packages and action count before applying changes. Merge preserves other apps and the current global dock-visibility setting. It replaces matching action plans and preserves an existing per-app visibility choice or hold action when the imported profile omits it. Replace applies the complete imported profile list and its visibility setting. Both operations write atomically. The schema rejects unsupported versions, invalid UTF-8, unknown actions or fields, out-of-range values, duplicate apps or window variants, and files larger than 1 MB. The encoded result must also fit within 1 MB.

```json
{
  "schemaVersion": 1,
  "appVersion": "0.2.0",
  "selectedAppsOnly": true,
  "profiles": [
    {
      "package": "example.notes",
      "mode": "NOTES",
      "showDock": true,
      "holdAction": "UNDO",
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

## Distribution

Source is licensed under Apache-2.0. GitHub Releases and F-Droid are the intended distribution channels. Google Play distribution would require a separate AccessibilityService policy review and declaration.

Platform references [AccessibilityService APIs](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService), [Accessibility window bounds](https://developer.android.com/reference/android/view/accessibility/AccessibilityWindowInfo), [AccessibilityService configuration](https://developer.android.com/reference/android/accessibilityservice/AccessibilityServiceInfo), [Accessibility settings intent](https://developer.android.com/reference/android/provider/Settings#ACTION_ACCESSIBILITY_SETTINGS), [restricted settings](https://support.google.com/android/answer/12623953), [manifest merger](https://developer.android.com/build/manage-manifests), [multiprocess DataStore](https://developer.android.com/topic/libraries/architecture/datastore#use-datastore-in-multiprocess-code), [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files), and [Google Play AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491).

### Sign an update for GitHub Releases

Bump `versionCode` and `versionName` in `app/build.gradle.kts`. Keep the original private PKCS#12 keystore and its password in separate secure backups. Use the same keystore and alias `pendock-release` so an APK can update an existing signed installation. If Android reports a signing conflict with a debug installation, export your app profiles before uninstalling that installation.

Use JDK 17 or newer, SDK Platform 37, and Android Build Tools 36.0.0. Replace the keystore path with your private copy. The signing command prompts for its password.

```bash
./gradlew :app:assembleRelease
build_tools="$ANDROID_HOME/build-tools/36.0.0"
"$build_tools/zipalign" -P 16 -f 4 \
  app/build/outputs/apk/release/app-release-unsigned.apk /tmp/pendock-aligned.apk
"$build_tools/apksigner" sign --ks /path/to/pendock-release.p12 \
  --ks-key-alias pendock-release --out pendock-release.apk /tmp/pendock-aligned.apk
"$build_tools/apksigner" verify --verbose --print-certs pendock-release.apk
```

Compare the printed SHA-256 certificate fingerprint with the previous signed release. Once verified, attach the signed APK to the new GitHub Release. Keep the private keystore out of the repository and release attachments.
