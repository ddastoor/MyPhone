# MyPhone (`Phone` — Private Google Phone Clone)

A clean, Material 3 Google Phone clone for private personal use (`com.myphone.dialer`), built with Jetpack Compose, Android Telecom (`InCallService` + `CallScreeningService`), and wildcard (`*` / `?`) call-blocking support.

## Download & Installable APK
- **GitHub Releases:** [Latest Release (`MyPhone-v1.4.1.apk`)](https://github.com/ddastoor/MyPhone/releases/latest)
- **Local Release Build:** `dist/MyPhone-v<version>.apk` (and `MyPhone-installable.apk`), R8-shrunk, signed with APK Signature Schemes v1, v2, and v3, and 16 KB page-aligned.
- **Version Sync (Single Source of Truth):**
  - [`version.properties`](./version.properties) defines `VERSION_NAME` and `VERSION_CODE`.
  - `app/build.gradle.kts` injects those values into `BuildConfig.VERSION_NAME` and `BuildConfig.VERSION_CODE`, which are rendered directly on the main search bar (`v1.4.1`) and in **Settings → About**, and stamped into the released APK (`MyPhone-v1.4.1.apk`) and GitHub Release tag (`v1.4.1`).
- **Compatibility:**
  - Works on **all Android 10+ phones** (Pixel, Samsung One UI, OnePlus/Oppo/Realme OxygenOS/ColorOS, Xiaomi/Redmi/Poco HyperOS/MIUI, Vivo/iQOO FuntouchOS, Motorola, Sony, Nothing, etc.) as well as **future Android releases** (`minSdk = 29`, `targetSdk = 36`, universal `arm64-v8a`/`armeabi-v7a`/`x86`/`x86_64`).
  - Dual-SIM support (`STATE_SELECT_PHONE_ACCOUNT` SIM chooser dialog with "Set as default for calls").
  - Isolated API 34+ `CallEndpoint` routing (for Bluetooth LE Audio and Android 14–17+) with clean `CallAudioState` fallback on Android 10–13.
  - Responsive layout & dialpad height tested across tall Pixel viewports (`411dp × 914dp`) and compact non-Pixel 16:9 screens (`360dp × 640dp`).

### Installing on Any Android Phone (Pixel or Non-Pixel)
Via ADB:
```bash
adb install -r dist/MyPhone-v1.4.1.apk
```
Or download `MyPhone-v1.4.1.apk` from the [GitHub Releases page](https://github.com/ddastoor/MyPhone/releases/latest) directly on your phone and open it in your Files app (allow "Install unknown apps" when prompted).

On first launch (or whenever it is not the default phone app), the app automatically checks `RoleManager.ROLE_DIALER` (with `ACTION_CHANGE_DEFAULT_DIALER` fallback for older/OEM skins) and pops up the Android **Default Phone App chooser**.

> **Tip for Samsung, Xiaomi, OnePlus, Oppo, & Vivo devices:** In the app's **Settings → Device & background reliability**, tap **Background call screening** and set battery optimization to **Unrestricted** so OEM power savers do not put `CallScreeningService` to sleep.

## Features
- **Default Phone App & Call Screening Integration:** Implements `InCallService` (`IN_CALL_SERVICE_UI` with native OS Telecom continuous ringing), `CallScreeningService`, `ACTION_DIAL` (`tel:` and empty), `ACTION_VIEW` (`tel:`, call log), and `NotificationCompat.CallStyle` (`phoneCall` foreground service).
- **Wildcard Regular Expression Call Blocking (`*` and `?`):**
  - `*` matches **zero or more digits** (e.g., `+1800*`, `*9999`, `+1800*99`)
  - `?` matches **exactly one digit** (e.g., `555????`, `+9198????????`, `????`)
  - Supports exact numbers and wildcard patterns across 85+ country calling codes, label tags, per-rule enable/disable switches, match-count tracking, file-based `.json` export/import via Android Storage Access Framework (`myphone-block-rules.json`), and a live **"Test a phone number"** verifier.
  - **Safety & Privacy Controls:** Outgoing calls and emergency numbers (`911`, `112`, `999`, `100`, `108`, `000`, etc.) are never blocked; unknown/private/restricted callers and saved-contact bypass for wildcard rules are configurable; STIR/SHAKEN spam filtering is supported; and every blocked call is recorded in Blocked Call History + the Recents **Blocked** filter.
  - **Dual-Layer Enforcement:** Evaluates incoming calls in `PhoneCallScreeningService` and also performs defense-in-depth screening in `PhoneInCallService` before ringing or showing UI.
- **Google Phone UI & Calling Features:**
  - **Main Header Badge:** Subtle `v<VERSION_NAME>` pill displayed on the main screen search bar (tapping opens Settings).
  - **Favorites:** 3-column favorite grid, computed Frequents list, and quick-add favorite picker.
  - **Recents:** Filter chips (`All`, `Missed`, `Contacts`, `Blocked`), `Today` / `Yesterday` / `Older` grouping, consecutive call collapsing, and inline expandable actions (Message, Add contact, Block/Pattern, Call details, Copy, Edit before call, Delete).
  - **Contacts:** Alphabetical A–Z sections, Create/Edit Contact, Contact Detail modal sheet (favorite toggle, multi-number call/SMS, recent history, block/unblock).
  - **Voicemail:** Visual voicemail list with playback progress, transcription text, call-back, delete, and one-tap voicemail dial (`*86` configurable).
  - **Dialpad:** Slide-up keypad with live T9 contact search (including diacritic normalization), DTMF tones + haptics, `0` long-press `+`, `1` long-press Voicemail, `*` long-press `,` (2s IVR pause), `#` long-press `;` (IVR wait prompt), clipboard paste, 2-tap redial, and USSD/MMI `#` URI encoding (`*#06#`).
  - **In-Call & Interactive Voice Response (IVR) Screen:**
    - Pure white (`#FFFFFF`) Google Phone surface across incoming, outgoing, active, hold, and IVR call states with Force-Dark protection (`android:forceDarkAllowed="false"`), light system bars, and high-contrast foreground controls.
    - **Anti-Pocket-Pickup Swipe Bar:** Incoming calls use a Google Phone-style horizontal swipe mechanism (**swipe left-to-right to answer**, **swipe right-to-left to decline**); taps, vertical rubs, and short accidental pocket brushes snap back without picking up, alongside quick SMS decline and volume-key ringer silence.
    - Dual-SIM account chooser, and proximity screen-off lock when held to ear.
    - Full IVR Keypad mode with serialized non-overlapping DTMF tone queue, local audible DTMF + haptic feedback, `ABC`–`WXYZ` dial-by-name sublabels, concurrent **Mute** and **Speaker / Audio route** controls, **Paste & send** for SMS OTPs/account numbers, and `"Send IVR tones?"` confirmation dialogs for `;` post-dial extensions.
    - Ongoing call controls: live timer, Mute, DTMF Keypad, Speaker/Bluetooth/Headset audio routing, Hold/Resume, Swap, Merge Conference, Add Call, and End Call.
  - **Settings:** Blocked numbers & wildcard rules, Caller ID & spam, Theme (System / Light / Dark + Material You dynamic color with clean fallback on non-Pixel skins), Contact sort order, Dialpad tones & haptics, Quick responses, Voicemail number, Calling accounts (with OEM fallback intents), Device & background reliability, and About (synced version & build number).

## Building, Testing, & Releasing
```bash
# Run all 87 unit, integration, and Robolectric Compose UI gesture, pixel-render & file-picker tests
./gradlew testDebugUnitTest

# Build and verify aligned/signed APK matching version.properties
./scripts/publish-release.sh

# Bump version.properties, commit, then tag & publish a synced GitHub Release:
./scripts/publish-release.sh --publish
```
