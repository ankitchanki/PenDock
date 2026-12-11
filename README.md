<p align="center">
  <img src="docs/ui/14-launcher-icon.svg" width="88" alt="PenDock icon">
</p>
<h1 align="center">PenDock</h1>
<p align="center">A floating toolbar and pen wheel for Android tablets. Map tools in your favorite notes app, switch colors, and scroll without leaving the page.</p>
<p align="center">
  <a href="#install-and-set-up">Setup</a> ·
  <a href="#pen-input-and-samsung-tablets">S Pen</a> ·
  <a href="#ui-previews">Previews</a> ·
  <a href="#build-and-test">Build</a> ·
  <a href="https://github.com/ankitchanki/PenDock/releases">All releases</a>
</p>
<p align="center">Android 10+ · Runs offline · No account or API key · Apache 2.0</p>

## Which version should I use?

| Version | Availability |
| --- | --- |
| **0.5.6 · code 12** | [Staged source](https://github.com/ankitchanki/PenDock/tree/release/v0.5.6). The release build has been checked, but no signed 0.5.6 update has been verified. |
| **0.5.5 · prerelease** | [Download the last verified signed APK](https://github.com/ankitchanki/PenDock/releases/download/v0.5.5/pendock-v0.5.5-signed.apk) · [Release notes](https://github.com/ankitchanki/PenDock/releases/tag/v0.5.5). This installer does **not** include the fixes below. |

<details>
<summary>Verify the 0.5.5 download</summary>

The APK hash identifies this one file. The certificate fingerprint identifies the signer across updates.

- APK SHA-256: `50d692478a30a73884b8b58982ec25043a5c118aeb5f0a29369329adf9441b82`
- Signing certificate SHA-256: `204fb24f0e6902b14e799a55c80dea2b6d58d4e5d5e78bc5bcf86381567ef694`

</details>

## What changed in 0.5.6

- **Wheel → Tools:** tap the icon or label to run a tool. Hold either part of a mappable row to open Mapper.
- **Reordering:** release a tool while the list is scrolling. Pending scroll callbacks stop immediately so they cannot shift the drop position.
- **Mapper:** in a short pane, the controls move around the crosshair. After **Test tap**, the result scrolls into view separately from **Cancel**, **Test tap**, and **Save**.
- **Motion:** the wheel opens from the handle direction and folds away on collapse. Grip feedback and color swipes settle smoothly, respect Android’s animation settings, and reset if rotation or locking interrupts a drag.
- **Pen input:** the wheel recognizes stylus-tip and eraser-end hover. Removing the handle cancels pending hover activation. Hardware shortcuts still require verified Android key delivery.

## Install and set up

1. Install a **signed** APK from [Releases](https://github.com/ankitchanki/PenDock/releases). Enable **PenDock** in Android’s **Accessibility** settings. On Android 13+, follow the setup screen’s **Allow restricted settings** guidance only if you trust the APK.
2. Open a notes app and tap the floating handle. Go to **Dock settings → Visibility** to choose apps. In split screen, the dock follows the focused pane.
3. Drag the six-dot grip to float the toolbar, or drop near an edge to dock it. **Dock settings → Screen edge** also controls placement and idle behavior.
4. In **Dock settings → Tools**, choose **Add a tool**. Hold a row’s grip to reorder it. Drag near the ends to scroll. The order is saved per app; TalkBack users can use the grip’s move actions.

## Pen input and Samsung tablets

Run the pen detection wizard with the tip hovering, touching the screen, and away from the tablet. The wizard distinguishes pen touches in PenDock from button events delivered while another app has focus.

| Result | How to use it |
| --- | --- |
| **T2 · hardware button** | Android 14+ must deliver a complete primary stylus key press and release outside PenDock. In **Dock settings → This app**, try **Hold and release → Undo** and **Triple tap → Redo**. If the app also responds, enable **Own the stylus button in this app**. |
| **T3 · edge pill** | Use the same tap and hold gestures on the on-screen pill. This is the fallback on Android 10–13 or when the manufacturer intercepts the key. |

**Galaxy Tab S10 FE+:** the bundled S Pen does not support Bluetooth remote Air Actions. Near-screen hover and the side button are different input paths. One UI may keep the button event even when hover works. PenDock uses public Android APIs, not a private Samsung service. [Samsung’s compatibility guide](https://www.samsung.com/us/support/troubleshoot/TSG10003504/)

## Use the dock and wheel

- **Wheel:** tap **Pen**, then tap the center pen to select it or drag it to move the wheel. Drop near an edge to pin it for this app. The upper arc shows mapped colors; swipe for more. The lower arc shows the first two eligible actions in dock order, excluding pen, colors and scrolling. **Tools** lists every configured tool, including Lasso and Screenshot if added. Narrow panes use a scrollable strip.
- **Colors:** use the gear in **Tools** to open **Map pen tool** or **Map colors**. Map each swatch separately. The ring marks the last color selected through PenDock.
- **Handles:** tap **−** to minimize the dock or wheel independently. Tap the three dots to restore the dock. Tap or hover over a pinned mini pen to reopen the wheel. Drag the mini pen to reposition it, or use **Pen and colors → Prevent accidental dragging**.
- **Scroll:** try **Auto** first, then **1 finger** or **2 fingers**. For apps such as Xennotes, test **2 fingers** on a blank note. The two paths move in parallel; Android controls the [injected touch type](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-15.0.0_r1/services/accessibility/java/com/android/server/accessibility/MotionEventInjector.java). Some apps distinguish these gestures from physical fingers.
- **Touch lock:** tap the padlock to let touches pass through the toolbar. Hold the padlock to unlock.

### Map an app control

1. In a disposable note, hold **Undo** or **Redo** on the unlocked toolbar and choose **Map Undo** or **Map Redo**. For Lasso, hold its row in the wheel’s **Tools** list.
2. Place the center dot on the app’s actual control. **Test tap** briefly hides Mapper and performs a real action. Check the note itself: successful dispatch does not prove the intended control responded.
3. Choose **Save** to retain the mapping for the app, or **Cancel** to leave without saving. Retest after a toolbar redesign, rotation or split-screen resize if a mapping misses.

### Profiles and troubleshooting

- **Dock settings → This app → Profile files** opens Android’s document picker. Export before uninstalling. JSON files are limited to 1 MiB. **Merge** keeps other apps and the current visibility mode. **Replace** applies the imported profiles and visibility mode together.
- If a command misses, focus the target app, dismiss covering dialogs, and retest the control. If the pen button is silent, rerun detection or use the edge pill.
- Open **Troubleshoot and report a bug** to check service status and compare pen and finger input. Preview the local report before [filing an issue](https://github.com/ankitchanki/PenDock/issues). Include device model, Android / One UI version, target app and steps to reproduce.

## UI previews

<img src="docs/ui/17-scroll-typing.svg" width="860" alt="Horizontal PenDock toolbar with a vertical scroll panel above the keyboard">

Drag the grip to place the horizontal toolbar within the active app, or drop it near an edge to dock vertically. The toolbar uses the space above the keyboard so the editor can keep focus. When the floating toolbar collapses, its three-dot handle stays at the saved position. These editable SVGs are interface mockups.

### Pen wheel

<img src="docs/ui/pen-wheel/09-independent-docks.svg" width="860" alt="Active radial pen wheel docked on the left, with the main toolbar minimized to three dots on the right">

| | |
| --- | --- |
| [01 · Tap Pen](docs/ui/pen-wheel/01-tap-pen.svg) | [02 · Opening motion](docs/ui/pen-wheel/02-opening-motion.svg) |
| [03 · Open wheel](docs/ui/pen-wheel/03-open-wheel.svg) | [04 · Swipe through colors](docs/ui/pen-wheel/04-swipe-colors.svg) |
| [05 · Select Yellow](docs/ui/pen-wheel/05-select-color.svg) | [06 · Open mapping](docs/ui/pen-wheel/06-map-options.svg) |
| [07 · Drag the wheel to an edge](docs/ui/pen-wheel/07-pin-and-move.svg) | [08 · Hover to reopen](docs/ui/pen-wheel/08-hover-reopen.svg) |
| [09 · Minimize the main toolbar](docs/ui/pen-wheel/09-independent-docks.svg) | [10 · Move the mini pen handle](docs/ui/pen-wheel/10-mini-handle-drag.svg) |
| [11 · Open the wheel’s Tools list](docs/ui/pen-wheel/11-wheel-tools.svg) | [12 · Drag a tool to reorder](docs/ui/pen-wheel/12-drag-reorder.svg) |
| [13 · Mapper after Test tap](docs/ui/pen-wheel/13-mapper-test.svg) | |

[Download the original 0.5.5 wheel and Mapper mockups (SVG ZIP)](https://github.com/ankitchanki/PenDock/releases/download/v0.5.5/PenDock-pen-wheel-svg.zip)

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

## Permissions and privacy

PenDock is an Android accessibility service. It can inspect exposed window controls, request key filtering, display an accessibility overlay, and dispatch gestures. Enable it only if you are comfortable granting that access. You can turn it off in Android’s Accessibility settings.

- The app does not request internet, broad storage, or **Draw over other apps** permission. Android binds the service with `BIND_ACCESSIBILITY_SERVICE`. The packaged manifest includes an app-scoped AndroidX receiver permission.
- Profiles stay on the device unless you export them. Automatic backup is disabled. Detection trials run in memory; PenDock remembers whether the hardware key was verified.
- See the [manifest](app/src/main/AndroidManifest.xml) and [service configuration](service/src/main/res/xml/accessibility_service_config.xml).

## Android stack

Kotlin 2.2.10 · Gradle 9.6.0 · Android Gradle Plugin 9.5.0 · min SDK 29 · compile/target SDK 37 (Android 17). [Version catalog](gradle/libs.versions.toml)

| Module | Responsibility |
| --- | --- |
| [app](app/) | Manifest, launcher and [version metadata](app/build.gradle.kts) |
| [core](core/) | Gesture state, target geometry, profile schema and validation |
| [service](service/) | Input detection, native Views and Canvas overlays, Mapper and action dispatch |
| [storage](storage/) | Multiprocess DataStore and JSON persistence |
| [ui](ui/) | Setup, detection wizard, diagnostics and file transfer in the separate UI process |

The default hold threshold is 350 ms; the tap gap is 300 ms. A mapping can use a control selector, a saved coordinate, or a macro of up to eight steps. Coordinate matches prefer orientation plus pane width, then orientation, then the general mapping.

## Build and test

Use JDK 21, Android SDK Platform 37, Build Tools 36.0.0 and the checked-in Gradle wrapper. Set `ANDROID_HOME` to the SDK directory. On Windows use `gradlew.bat`.

```bash
./gradlew :core:testDebugUnitTest :service:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

This produces `app/build/outputs/apk/release/app-release-unsigned.apk`. **It is not an installer.** For development on a separate test device:

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

A debug key cannot update a release-signed installation. Export profiles before uninstalling a build signed with a different key.

### Verification status

The staged 0.5.6 code passed **70/70 JVM tests** (31 core, 39 service), release assembly, ZIP integrity and 16 KB alignment checks. Debug lint reported **0 errors, 4 warnings**: three version notices and an incompatible AndroidX Lifecycle lint library that skipped two checks. The packaged manifest identifies `com.pendock.app`, code 12, target SDK 37.

These are build checks, not tablet certification. Physical S Pen routing, One UI 9 on Android 17, large text, keyboard and split-screen behavior, animation smoothness, memory and battery use still need device testing. [Device checklist](docs/device-verification.md) · [Roadmap](docs/roadmap.md)

## Publish a stable update

For maintainers: use the **original release signing key**. Do not create a replacement key or publish a debug or unsigned APK as an update. If the original signer is unavailable, stop before publishing the installer.

1. Build the exact reviewed commit using the command above. Confirm the package, version name and increasing version code in [app/build.gradle.kts](app/build.gradle.kts).
2. Set `PENDOCK_KEYSTORE` to the original private keystore path outside the repository. Run the following in Bash. Let `apksigner` prompt for passwords.

```bash
set -euo pipefail
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.0.0"
work="$(mktemp -d)"
apk="$work/pendock-v0.5.6-signed.apk"
"$tools/zipalign" -P 16 -f 4 \
  app/build/outputs/apk/release/app-release-unsigned.apk "$work/aligned.apk"
"$tools/apksigner" sign --ks "${PENDOCK_KEYSTORE:?Set PENDOCK_KEYSTORE}" \
  --ks-key-alias pendock-release --out "$apk" "$work/aligned.apk"
"$tools/zipalign" -c -P 16 4 "$apk"
certs=$("$tools/apksigner" verify --verbose --print-certs "$apk")
expected=204fb24f0e6902b14e799a55c80dea2b6d58d4e5d5e78bc5bcf86381567ef694
grep -Fxq "Signer #1 certificate SHA-256 digest: $expected" <<< "$certs" || {
  echo "Wrong signing certificate. Do not publish." >&2
  exit 1
}
"$tools/aapt2" dump badging "$apk" | grep -E '^(package:|targetSdkVersion:|uses-permission:)'
sha256sum "$apk"
```

3. Check the package and permissions. Install over the last signed build on a test tablet using `adb install -r "$apk"`. Verify retained profiles and run the [device checklist](docs/device-verification.md).
4. Tag the verified commit, attach the signed APK and its SHA-256 to the matching [GitHub release](https://github.com/ankitchanki/PenDock/releases), and publish it as a stable release, not a prerelease. Verify the downloaded asset before updating the installer links and status above. Never upload the keystore or passwords.

[Apache License 2.0](LICENSE)
