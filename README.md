<p align="center">
  <img src="docs/ui/14-launcher-icon.svg" width="92" alt="PenDock's 2C Vertical Dock icon">
</p>
<h1 align="center">PenDock</h1>
<p align="center">A floating stylus toolbar for Android tablets. Arrange tools, scroll, and switch mapped pen colors from the dock in the apps you choose.</p>
<p align="center">
  <a href="https://github.com/ankitchanki/PenDock/releases/download/v0.5.5/pendock-v0.5.5-signed.apk"><strong>Download signed APK (v0.5.5)</strong></a>
  · <a href="https://github.com/ankitchanki/PenDock/releases">All releases</a>
  · <a href="#android-stack">Android stack</a>
</p>
<p align="center">Android 10+ · Apache-2.0</p>

## UI previews

<img src="docs/ui/17-scroll-typing.svg" width="860" alt="Horizontal PenDock toolbar with a vertical scroll panel above the keyboard">

Drag the grip to place the horizontal toolbar within the active app, or drop it near an edge to dock vertically. The toolbar uses the space above the keyboard so the editor can keep focus. When the floating toolbar collapses, its three-dot handle stays at the saved position. These editable SVGs are interface mockups.

### Pen wheel

<img src="docs/ui/pen-wheel/09-independent-docks.svg" width="860" alt="Active radial pen wheel docked on the left, with the main toolbar minimized to three dots on the right">

| | |
| --- | --- |
| [01 · Tap Pen](docs/ui/pen-wheel/01-tap-pen.svg) | [02 · Opening rotation](docs/ui/pen-wheel/02-opening-motion.svg) |
| [03 · Open wheel](docs/ui/pen-wheel/03-open-wheel.svg) | [04 · Swipe through colors](docs/ui/pen-wheel/04-swipe-colors.svg) |
| [05 · Select Yellow](docs/ui/pen-wheel/05-select-color.svg) | [06 · Open mapping](docs/ui/pen-wheel/06-map-options.svg) |
| [07 · Drag the wheel to an edge](docs/ui/pen-wheel/07-pin-and-move.svg) | [08 · Hover to reopen](docs/ui/pen-wheel/08-hover-reopen.svg) |
| [09 · Minimize the main toolbar](docs/ui/pen-wheel/09-independent-docks.svg) | [10 · Move the mini pen handle](docs/ui/pen-wheel/10-mini-handle-drag.svg) |
| [11 · Open the wheel’s Tools list](docs/ui/pen-wheel/11-wheel-tools.svg) | [12 · Drag a tool to reorder](docs/ui/pen-wheel/12-drag-reorder.svg) |
| [13 · Mapper after Test tap](docs/ui/pen-wheel/13-mapper-test.svg) | |

[Download the pen wheel and Mapper SVGs](https://github.com/ankitchanki/PenDock/releases/download/v0.5.5/PenDock-pen-wheel-svg.zip)

<details>
<summary>Setup and pen detection</summary>

<img src="docs/ui/01-setup.svg" width="860" alt="Two-column PenDock setup on a wide tablet">

<img src="docs/ui/02-pen-detection.svg" width="420" alt="Pen Detection Wizard and its test area">

</details>

<details>
<summary>Notes, browser and media docks</summary>

<img src="docs/ui/08-notes-toolbar.svg" width="860" alt="Notes dock with Undo, Redo, scroll controls, and pen options">

<img src="docs/ui/10-browser-dock.svg" width="860" alt="Vertical browser dock with navigation and scrolling">

<img src="docs/ui/11-reading-media.svg" width="860" alt="Reading and media toolbar with highlighting, screenshot, scrolling, and playback">

</details>

<details>
<summary>Touch lock, floating settings, and idle pill</summary>

<img src="docs/ui/19-touch-lock.svg" width="860" alt="Locked toolbar with muted controls and a hold-to-unlock padlock">

<img src="docs/ui/15-floating-settings.svg" width="860" alt="Compact dock menu showing tools, pen colors, scrolling, placement, app settings and visibility">

<img src="docs/ui/12-idle-pill.svg" width="860" alt="Floating dock collapsed to three dots in the note">

</details>

### Map Undo or Redo directly from the dock

<p>
  <img src="docs/ui/dock-mapping/01-hold-to-map.svg" width="47%" alt="Hold Undo to open Map Undo above the horizontal toolbar">
  <img src="docs/ui/dock-mapping/02-target-control.svg" width="47%" alt="Move the floating crosshair onto the notes app Undo button">
</p>

[Testing the tap](docs/ui/dock-mapping/03-test-and-save.svg) · [Saved confirmation](docs/ui/dock-mapping/04-mapping-saved.svg) · [Vertical dock](docs/ui/dock-mapping/05-vertical-dock.svg)

<details>
<summary>Mapper and profile import</summary>

<img src="docs/ui/09-mapper.svg" width="860" alt="Mapper crosshair aligned with a control in a notes app">

<p>
  <img src="docs/ui/07-import-preview.svg" width="44%" alt="Profile import preview with Merge and Replace options">
  <img src="docs/ui/13-document-picker.svg" width="44%" alt="Android document picker for profile files">
</p>

</details>

<details>
<summary>Diagnostics and bug reports</summary>

<p>
  <img src="docs/ui/16-diagnostics.svg" width="44%" alt="Diagnostics with service status and a touch test pad">
  <img src="docs/ui/18-report-preview.svg" width="44%" alt="Bug report preview before sharing">
</p>

</details>

## Run it on a tablet

1. Install the APK and enable **PenDock** in Android’s Accessibility settings. If Android 13 or later blocks the sideloaded app, use the **Allow restricted settings** instructions on PenDock’s setup screen.
2. Open your notes app and tap the PenDock handle. Under **Dock settings → Visibility**, choose which apps show it. In split-screen, visibility follows the focused pane.
3. Drag the toolbar’s six-dot grip to position it. Drop it near an edge or use **Dock settings → Screen edge** to dock there. When the toolbar fades or collapses, tap the handle at the saved position to reopen it.

**Customize the dock.** In **Dock settings → Tools**, use **Add a tool** or hold a row’s grip and drag it up or down. The list scrolls as you drag near its ends. Releasing a row saves the order for that app. TalkBack can move rows with the grip’s accessible actions. Use **This app** for app mode and pen gestures. Profile backup and restore are under **This app → Profile files** and use Android’s document picker.

**Pen and colors.** Tap **Pen** to open the wheel. Tap the center pen to select the app's pen tool, or drag it to move the whole wheel. Drop near an edge to pin it for that app. Drop farther in to leave it floating. Mapped swatches are on the upper arc, and you can swipe for additional colors. The lower arc shows two action shortcuts from the start of your dock order, skipping the pen, swatches and scroll controls. Tap **Tools** for the complete scrollable list in dock order, including actions such as Lasso and Screenshot. Tap the icon or label to run a tool, or hold either on a mappable tool to capture its control. The gear in the list opens **Map pen tool** and **Map colors**. The pen ring marks the last swatch you used from PenDock. Tap or hover over the small edge handle to reopen the wheel. Tight panes use a scrollable strip when the wheel cannot fit.

**Move the mini pen handle.** Collapse a pinned wheel, then drag its mini handle anywhere in the active app. It snaps if you release near an edge. Each app saves its own position. Under **Pen and colors**, the edge shortcuts place the handle directly, and **Prevent accidental dragging** locks the position while allowing taps on the handle and wheel.

**Minimize the main toolbar.** Tap **−** at its end to collapse it to three dots. The wheel stays open as you work. Tap the three dots to restore the toolbar, or use the wheel's own **−** to collapse it independently.

**Undo and Redo.** Hold **Undo** or **Redo** on the unlocked dock and tap **Map Undo** or **Map Redo**. Drag the crosshair onto the notes app’s own control, try **Test tap**, then **Save**. The mapping is saved to that app’s profile and the toolbar returns to its previous position. Use **Cancel** to return to the toolbar before saving. During **Test tap**, PenDock briefly hides the Mapper and checks that the captured point is visible. It clicks an unambiguous Android control at that point when available, or sends a screen tap. Check the note for the result shown by the app.

**Mapper controls.** The panel opens at the upper right and shifts beside the crosshair when it approaches the panel. After **Test tap**, the panel adjusts to the result message. If it cannot fit beside the marker in a short pane, it uses the larger space above or below it. **Cancel**, **Test tap**, and **Save** stay in a separate row while the message can scroll in tight panes.

**S Pen shortcuts.** To bind the physical button in Samsung Notes, open **Dock settings → This app** and set **Hold and release** to Undo and **Triple tap** to Redo. Run the wizard first to verify T2. If Notes also responds to the key, turn on **Own the stylus button in this app**. Use the same gestures on the pill if One UI intercepts the hardware button.

**Scrolling.** Open **Scroll** and choose **Auto**, **1 finger**, or **2 fingers** for the active app. In Xennotes, choose **2 fingers**, then tap an arrow. The two touch paths move in parallel without pinching. Android sends them through the touchscreen source with tool type unknown. Accessibility cannot set the tool type to physical finger. In Auto, compatible apps can use Android’s scroll action, including granular repeat on Android 15+. [Android motion event injector](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-15.0.0_r1/services/accessibility/java/com/android/server/accessibility/MotionEventInjector.java)

**Touch lock.** Tap the padlock to keep the toolbar visible while touches pass to the app underneath. Hold the padlock to unlock the toolbar.

Use **Troubleshoot and report a bug** to test pen and finger input and check the Accessibility connection. The report is assembled on-device for you to preview before sharing. The signed APK is a prerelease while tablet verification is pending. [Device checklist](docs/device-verification.md) · [Roadmap](docs/roadmap.md) · [Report an issue](https://github.com/ankitchanki/PenDock/issues)

## Android stack

| Area | Implementation |
| --- | --- |
| Language and build | Kotlin 2.2.10, Gradle Kotlin DSL, Gradle 9.6.0, Android Gradle Plugin 9.5.0 |
| Android SDK | Minimum API 29 (Android 10). Compile and target API 37 (Android 17). |
| Settings | Android Views in the floating dock. Tablet setup, diagnostics, and Android’s document picker run in the `:ui` process. |
| Dock | Kotlin and Android Views in `:service`. The service renders the dock with Canvas and vector drawables in a `TYPE_ACCESSIBILITY_OVERLAY` window. |
| Profile storage | Jetpack DataStore 1.2.1 in multiprocess mode and `kotlinx.serialization` 1.9.0. JSON import and export use Android’s document picker. |

The dock resolves actions through `AccessibilityService`. It can click an exposed `AccessibilityNodeInfo` control or dispatch a mapped tap or swipe into the focused app window. Dock Mapper saves an anchored position for the current orientation or pane width. It tests the control at that point before replay. The manifest requests no internet, storage or overlay permissions. [Version catalog](gradle/libs.versions.toml) · [Accessibility service configuration](service/src/main/res/xml/accessibility_service_config.xml)

<details>
<summary>Source layout and behavior</summary>

| Module | Code |
| --- | --- |
| [`app`](app/) | APK entry points, manifest, permission guards, and launcher icon |
| [`core`](core/) | Gesture state machine, target geometry, and profile schema |
| [`service`](service/) | Pen probe, dock, Mapper, and action resolution |
| [`storage`](storage/) | Atomic profile updates across `:ui` and `:service` |
| [`ui`](ui/) | Setup, detection wizard, diagnostics, and profile file transfer |

- **Input.** The wizard tests hover, contact, and away. On API 34+, a complete cross-app `KEYCODE_STYLUS_BUTTON_PRIMARY` pair verifies T2. T3 uses the edge pill. The default hold threshold is 350 ms and the tap window is 300 ms. Probe samples stay in memory.
- **Actions.** The resolver checks the focused window, tries a resource ID or localized description or label, then a saved coordinate, then an optional macro of up to eight steps. Coordinates prefer the matching orientation and width, then orientation alone, then the all-window mapping. A successful Android gesture callback confirms dispatch. Verify the effect in the target app.
- **Profiles.** The Mapper checks that the action plan still matches the one it opened before saving. JSON imports are limited to 1 MB. **Merge** keeps other apps and the current dock visibility mode. **Replace** applies the imported profiles and visibility mode together.
- **Permissions.** Use `apkanalyzer manifest permissions <apk>` or `aapt dump permissions <apk>` to check the release. AndroidX may contribute the app-scoped `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Android binds the service with `BIND_ACCESSIBILITY_SERVICE`. Backups are disabled by the app manifest.

</details>

## Build

Use JDK 17 or newer and Android SDK Platform 37. The Gradle wrapper pins the distribution and checks its SHA-256 checksum.

```bash
./gradlew :core:testDebugUnitTest :service:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For tablet checks, including split-screen, S Pen routing, memory, and battery, use the [device verification guide](docs/device-verification.md).

## Sign an update for GitHub Releases

Bump `versionCode` and `versionName` in [app/build.gradle.kts](app/build.gradle.kts). Sign with the same private keystore as the previous signed release so Android can install the update in place. If a debug installation uses a different certificate, export its profiles before uninstalling it.

With Android Build Tools 36.0.0 installed, run the commands below. Replace the keystore path with your private copy. The signing command prompts for its password.

```bash
./gradlew :app:assembleRelease
build_tools="$ANDROID_HOME/build-tools/36.0.0"
"$build_tools/zipalign" -P 16 -f 4 \
  app/build/outputs/apk/release/app-release-unsigned.apk /tmp/pendock-aligned.apk
"$build_tools/apksigner" sign --ks /path/to/pendock-release.p12 \
  --ks-key-alias pendock-release --out pendock-release.apk /tmp/pendock-aligned.apk
"$build_tools/apksigner" verify --verbose --print-certs pendock-release.apk
```

Check the certificate’s SHA-256 fingerprint against the previous signed release before attaching the APK. Keep the keystore and password in separate private backups. [GitHub Releases](https://github.com/ankitchanki/PenDock/releases)

[Apache License 2.0](LICENSE)
