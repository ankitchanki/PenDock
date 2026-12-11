<p align="center">
  <a href="docs/brand/pendock-icon.png"><img src="docs/brand/pendock-banner.webp" width="100%" alt="PenDock — A floating toolbar for Android"></a>
</p>

<p align="center">Map your notes app’s controls, switch pen colors and scroll without leaving the page.</p>
<p align="center">
  <a href="#install-and-set-up">Setup</a> ·
  <a href="#pen-input-and-samsung-tablets">S Pen</a> ·
  <a href="#real-app-screenshots">Screenshots</a> ·
  <a href="#use-the-dock-and-wheel">Dock &amp; wheel</a> ·
  <a href="#build-and-test">Build</a> ·
  <a href="https://github.com/ankitchanki/PenDock/releases">All releases</a>
</p>
<p align="center">Android 10+ · Runs offline · No account or API key · Apache 2.0</p>

## Which version should I use?

| Version | Availability |
| --- | --- |
| **0.5.7 · code 13** | Source on `main`. The Android compatibility fix is here, but no signed v0.5.7 installer has been published. |
| **0.5.6 · code 12** | [Signed release](https://github.com/ankitchanki/PenDock/releases/tag/v0.5.6). Not recommended on Android 10: starting the Accessibility service can crash. Android 11 also had a call to the same unsupported API, so wait for v0.5.7 there as well. |

<details>
<summary>Verify the published 0.5.6 APK</summary>

The APK hash identifies this one file. The certificate fingerprint identifies the signer across updates.

- APK SHA-256: `81f8db41c2a61d9450bbaa5b385d543236ec65304b2fdf414cf72eb83ee94f18`
- Signing certificate SHA-256: `204fb24f0e6902b14e799a55c80dea2b6d58d4e5d5e78bc5bcf86381567ef694`

</details>

## What changed in 0.5.7

- Compute overlay and target-window insets with public Android APIs supported on Android 10 and 11. This replaces the unsupported rectangle-inset overload.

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

## Real app screenshots

These are full-screen, losslessly encoded captures of the **PenDock 0.5.7 debug build** running on a clean **Android 10 (API 29)** tablet emulator at 1280 × 800. The PenDock Accessibility service started, taps opened the dock, the pen wheel and its Tools list, and Mapper’s **Test tap** started the stock Clock stopwatch. This is emulator evidence, not physical S Pen or One UI testing.

### Tablet setup

![PenDock's two-column setup screen on a landscape Android tablet emulator](docs/screenshots/pendock-setup.webp)

### Pen wheel

![PenDock pen wheel open alongside the floating dock over Android Display settings](docs/screenshots/pendock-wheel.webp)

### Tools list

![PenDock Tools list open over Android Display settings](docs/screenshots/pendock-tools.webp)

### Mapper after Test tap

![Mapper on an Android emulator showing the running demo stopwatch, click result and all three action buttons](docs/screenshots/pendock-mapper.webp)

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

The 0.5.7 source passed **70/70 JVM tests** (31 core, 39 service). On the Android 10 emulator, the debug APK launched, the Accessibility service bound without the previous crash, and the floating dock, wheel and Tools list opened. Mapper started the emulator’s stopwatch through the mapped test click; Cancel, Test tap, and Save remained visible. The debug package identifies `com.pendock.app`, code 13, target SDK 37.

These checks do not certify Samsung hardware. Physical S Pen routing, One UI 9 on Android 17, large text, keyboard and split-screen behavior, animation smoothness, memory and battery use still need device testing. [Device checklist](docs/device-verification.md) · [Roadmap](docs/roadmap.md)

## Publish a stable update

For maintainers: use the **original release signing key**. Do not create a replacement key or publish a debug or unsigned APK as an update. If the original signer is unavailable, stop before publishing the installer.

1. Build the exact reviewed commit using the command above. Confirm the package, version name and increasing version code in [app/build.gradle.kts](app/build.gradle.kts).
2. Set `PENDOCK_KEYSTORE` to the original private keystore path outside the repository. Run the following in Bash. Let `apksigner` prompt for passwords.

```bash
set -euo pipefail
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.0.0"
work="$(mktemp -d)"
apk="$work/pendock-v0.5.7-signed.apk"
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
