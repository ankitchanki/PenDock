# PenDock

PenDock is an offline Android stylus toolbar for tablets. The launcher icon uses the 2C Vertical Dock design. This Phase 1 build contains the disclosure and system Accessibility setup. Its service receives and discards window-state notifications. Input detection, the toolbar, action execution, and the Mapper are later phases.

## Build

Use JDK 17 or newer and the Android SDK Platform 37. The wrapper pins Gradle 9.6.0 and verifies its SHA-256 checksum. AGP 9.5.0 supplies built-in Kotlin 2.2.10. The version catalog pins Compose BOM 2026.12.00 for the later settings UI. Phase 1 uses Android Views and has no Compose runtime dependency. The app supports Android 10 (API 29) and targets Android 17 (API 37).

| Module | Responsibility |
| --- | --- |
| `app` | Application manifest, launcher icon, package visibility, and permission-removal guards |
| `service` | System-bound accessibility service in `:service` |
| `ui` | Onboarding activity and Accessibility settings entry in `:ui` |

Run `./gradlew :app:assembleDebug :app:lintDebug`. The installable debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. Install it on a connected tablet with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Accessibility service configuration

| Attribute | Reason |
| --- | --- |
| `accessibilityEventTypes="typeWindowStateChanged"` | Allows future foreground-window tracking. Phase 1 discards the events. |
| `accessibilityFeedbackType="feedbackGeneric"` | Describes future visual toolbar feedback without announcing spoken feedback. |
| `accessibilityFlags="flagRetrieveInteractiveWindows\|flagReportViewIds"` | Enables later action-time window lookup in split-screen and view-ID selectors. |
| `canRetrieveWindowContent="true"` | Permits later reads of the target app’s UI tree for action resolution. |
| `canPerformGestures="true"` | Permits later mapped taps and swipes. |
| `canRequestFilterKeyEvents="true"` | Allows a future runtime request for key filtering during stylus detection. The filter flag is absent from the initial configuration. |
| `description` | Explains the service purpose and accurately describes the setup build. |
| `isAccessibilityTool="false"` | Identifies PenDock as a productivity utility. Android recognizes this declaration from API 31. |
| `notificationTimeout="100"` | Sets a 100 ms timeout for coalescing repeated events of the same type. |
| `settingsActivity` | Gives Android Accessibility settings a route back to the PenDock disclosure and setup. |

Android binds the exported service through `android.permission.BIND_ACCESSIBILITY_SERVICE`. This is a permission required of the binding process, not a permission requested by PenDock.

## Verify permissions
System auto backup is disabled. Android 12 and newer also receive explicit cloud backup and device transfer exclusions. Profile export will use the user-selected SAF destination.

In Android Studio, select the release variant and open the app manifest’s **Merged Manifest** tab. Confirm that the four removal markers for `INTERNET` and `ACCESS_NETWORK_STATE` (regular and SDK-23 declarations) leave no requested network permissions. For the packaged APK, run `apkanalyzer manifest permissions <apk>` or `aapt dump permissions <apk>`. Expect no network, storage, overlay, or package-wide visibility permissions. Check the merged manifest for the launcher-intent package visibility query and the separated activity and service processes.

## Setup checks

| Check | Galaxy Tab S with One UI | Non-Samsung Android tablet |
| --- | --- | --- |
| Disclosure and settings | Open PenDock, read the disclosure, and open Accessibility settings. Turn PenDock on, return, and verify the enabled state. Turn it off and verify the off state. | Repeat, checking the OEM’s installed or downloaded Accessibility apps section. |
| Sideloaded build | If Android blocks enablement, verify the documented restricted-settings path for the trusted test APK. Check the One UI help text. | Repeat where restricted settings apply. On Xiaomi, check that the help names Autostart without assuming that the option exists. |
| Rotation and split-screen | Open onboarding in portrait and landscape, then resize it in split-screen in both orientations. Check that the disclosure and button remain readable and scrollable. | Repeat with larger system text and TalkBack. Check that the status and headings are announced and the button remains reachable. |

When testing native stylus behavior on either device, this setup build should have no effect on drawing or barrel-button handling. Toolbar behavior, Mapper actions, and service memory measurements require later phases.

## Distribution

Source is licensed under Apache-2.0. GitHub Releases and F-Droid are the intended distribution channels. Google Play distribution would require a separate AccessibilityService policy review and declaration.

Platform references: [AccessibilityService configuration](https://developer.android.com/reference/android/accessibilityservice/AccessibilityServiceInfo), [Accessibility settings intent](https://developer.android.com/reference/android/provider/Settings#ACTION_ACCESSIBILITY_SETTINGS), [restricted settings](https://support.google.com/android/answer/12623953), [manifest merger](https://developer.android.com/build/manage-manifests), and [Google Play AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491).
