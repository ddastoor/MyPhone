# MyPhone (Private Google Phone Clone)

A clean, Material 3 Google Phone clone for private personal use (`com.myphone.dialer`), built with Jetpack Compose, Android Telecom (`InCallService` + `CallScreeningService`), and wildcard (`*` / `?`) call-blocking support.

## Download & Installable APK
- **GitHub Releases:** [Latest Release (`MyPhone-v1.13.0.apk`)](https://github.com/ddastoor/MyPhone/releases/latest)
- **Local Release Build:** `dist/MyPhone-v<version>.apk` (and `MyPhone-installable.apk`), R8-shrunk, signed with APK Signature Schemes v1, v2, and v3, and 16 KB page-aligned.
- **Version Sync (Single Source of Truth):**
  - [`version.properties`](./version.properties) defines `VERSION_NAME` and `VERSION_CODE`.
  - `app/build.gradle.kts` injects those values into `BuildConfig.VERSION_NAME` and `BuildConfig.VERSION_CODE`, which are rendered directly on the main search bar (`v1.13.0`) and in **Settings → About**, and stamped into the released APK (`MyPhone-v1.13.0.apk`) and GitHub Release tag (`v1.13.0`).
- **Compatibility:**
  - Works on **all Android 10+ phones** (Pixel, Samsung One UI, OnePlus/Oppo/Realme OxygenOS/ColorOS, Xiaomi/Redmi/Poco HyperOS/MIUI, Vivo/iQOO FuntouchOS, Motorola, Sony, Nothing, etc.) as well as **future Android releases** (`minSdk = 29`, `targetSdk = 36`, universal `arm64-v8a`/`armeabi-v7a`/`x86`/`x86_64`).
  - Dual-SIM support (`STATE_SELECT_PHONE_ACCOUNT` SIM chooser dialog with "Set as default for calls", active SIM badges, and per-contact preferred SIM selection).
  - Isolated API 34+ `CallEndpoint` routing (for Bluetooth LE Audio and Android 14–17+) with clean `CallAudioState` fallback on Android 10–13.
  - Responsive layout & dialpad height tested across tall Pixel viewports (`411dp × 914dp`) and compact non-Pixel 16:9 screens (`360dp × 640dp`).

### Installing on Any Android Phone (Pixel or Non-Pixel)
Via ADB:
```bash
adb install -r dist/MyPhone-v1.13.0.apk
```
Or download `MyPhone-v1.13.0.apk` from the [GitHub Releases page](https://github.com/ddastoor/MyPhone/releases/latest) directly on your phone and open it in your Files app (allow "Install unknown apps" when prompted).

On first launch (or whenever it is not the default phone app), the app automatically checks `RoleManager.ROLE_DIALER` (with `ACTION_CHANGE_DEFAULT_DIALER` fallback for older/OEM skins) and pops up the Android **Default Phone App chooser**.

> **Tip for Samsung, Xiaomi, OnePlus, Oppo, & Vivo devices:** In the app's **Settings → Device & background reliability**, tap **Background call screening** and set battery optimization to **Unrestricted** so OEM power savers do not put `CallScreeningService` to sleep.

## Features
- **Default Phone App & Call Screening Integration:** Implements `InCallService` (`IN_CALL_SERVICE_UI` with native OS Telecom continuous ringing), `CallScreeningService`, `ACTION_DIAL` (`tel:` and empty), `ACTION_VIEW` (`tel:`, call log), and `NotificationCompat.CallStyle` (`phoneCall` foreground service).
- **Wildcard Regular Expression Call Blocking (`*` and `?`):**
  - `*` matches **zero or more digits** (e.g., `+1800*`, `*9999`, `+1800*99`)
  - `?` matches **exactly one digit** (e.g., `555????`, `+9198????????`, `????`)
  - Supports exact numbers and wildcard patterns across 85+ country calling codes, one-tap **Smart Series Blocker** presets from Recents (Exact, `????` last 4 digits, `*` series prefix, India `+91`/`0`-STD/`140*`/`1600*` headers + live matching recent calls/contacts preview), label tags, per-rule enable/disable switches, match-count tracking, file-based `.json` export/import via Android Storage Access Framework (`myphone-block-rules.json`), and a live **"Test a phone number"** verifier.
  - **Optional Repeat-Caller Breakthrough & Blocking Schedules:** Optional toggle (off by default) to allow repeat calls from the same caller within 3 minutes past wildcard/unknown blocks, plus schedule modes including **Strictly All** (24/7 default), **Night hours** (22:00–07:00), **Work hours** (09:00–18:00), and **Custom** time windows.
  - **Multi-Signal Offline Spam Protection:** Combines STIR/SHAKEN attestation, India (`140*`/`1600*`) & international telemarketer/wangiri prefix intelligence, short-ring velocity heuristics, and an on-device Spam Reputation DB (`Report spam` with category tags or mark `Not spam` verified safe), with configurable protection modes (`Warn only`, `Silence spam ringer`, `Auto-reject spam`) and clear spam warnings across notifications, `InCallScreen`, and `RecentsScreen`.
  - **Timed Blocks & Temporary Contacts (TTL):** Optional auto-expiry (`1 hour`, `24 hours`, `3 days`, `7 days`) on block rules and local temporary contacts (`expires_at_millis`) so short-term interactions and temporary series blocks expire automatically.
  - **Safety & Privacy Controls:** Outgoing calls and emergency numbers (`911`, `112`, `999`, `100`, `108`, `000`, etc.) are never blocked; unknown/private/restricted callers and saved-contact bypass for wildcard rules are configurable; and every blocked/completed call (including calls answered/disconnected from the heads-up notification popup) is reliably recorded and reconciled into Recents with zero duplicates.
  - **Dual-Layer Enforcement:** Evaluates incoming calls in `PhoneCallScreeningService` and also performs defense-in-depth screening in `PhoneInCallService` before ringing or showing UI.
- **Google Phone UI & Calling Features:**
  - **Main Header Badge:** Subtle `v<VERSION_NAME>` pill displayed on the main screen search bar (tapping opens Settings); overflow menu links directly to **Call insights**, Blocked numbers, and Settings.
  - **Favorites & Stay-in-Touch Cadences:** 3-column favorite grid with optional check-in cadence nudges (`7`, `14`, or `30` days overdue badge), computed Frequents list, and quick-add favorite picker.
  - **Recents & Callback Reminders:** Horizontally scrollable filter chips (`All`, `Missed`, `Contacts`, `Spam`, `Non-spam`, `Blocked`) plus a Settings toggle to hide Blocked & Spam calls from `All`, `Today` / `Yesterday` / `Older` grouping, consecutive call collapsing, SIM badges, inline pinned call notes, upcoming **Callback Reminders** (`15 min`, `1 hour`, `Tonight`, `Custom`, snooze, Call Now, and one-tap Add to Calendar), and expandable actions (Direct Chat, Message, Remind, Add contact, Smart Series Block / Pattern, Report Spam / Not Spam, Note, Call details, Copy, Edit before call, Delete).
  - **Direct Chat Without Saving Contact:** One-tap launcher (`WhatsApp`, `Signal`, `Telegram`, `SMS`) from Recents and Dialpad with automatic `+91`/regional E.164 country code normalization via `DirectChatHelper` without adding `INTERNET` permission.
  - **Contacts:** Alphabetical A–Z sections, Create/Edit Contact (with optional Temporary Contact TTL expiry), Contact Detail modal sheet (favorite toggle, multi-number call/SMS, saved IVR shortcuts, per-contact preferred SIM, Stay-in-Touch cadence, Callback reminder, offline **vCard QR code sharing**, call notes, recent history, Block/Report Spam).
  - **Voicemail:** Visual voicemail list with real `MediaPlayer` audio + Speaker/Earpiece toggle when available (and clean simulated scrubber fallback when unavailable), transcription text, call-back, delete, and one-tap voicemail dial (`*86` configurable).
  - **Dialpad:** Slide-up keypad with live T9 contact search (including diacritic normalization) + searchable call notes, **Smart Extension/PIN Paste Parser** (`ext`, `x`, `PIN` -> `;` / `,`), Direct Chat button, DTMF tones + haptics, `0` long-press `+`, `1` long-press Voicemail, configurable **Speed-Dial (`2`–`9`)** with a searchable **"Select from contacts"** picker, `*` long-press `,` (2s IVR pause), `#` long-press `;` (IVR wait prompt), clipboard paste, 2-tap redial, and USSD/MMI `#` URI encoding (`*#06#`).
  - **In-Call & Interactive Voice Response (IVR) Screen:**
    - Pure white (`#FFFFFF`) Google Phone surface across incoming, outgoing, active, hold, and IVR call states with Force-Dark protection (`android:forceDarkAllowed="false"`), light system bars, active SIM badge, spam warning banner when flagged, **Incoming & Outgoing Call Context Card** (latest pinned note + last-call summary), and high-contrast foreground controls.
    - **Anti-Pocket-Pickup Swipe Bar:** Incoming calls use a Google Phone-style horizontal swipe mechanism (**swipe left-to-right to answer**, **swipe right-to-left to decline**); taps, vertical rubs, and short accidental pocket brushes snap back without picking up, alongside quick SMS decline and volume-key ringer silence.
    - **Call Ergonomics, Flip-to-Silence & Offline Caller ID Announcer:** Optional haptic vibration pulse on remote answer/disconnect, optional **Desk Auto-Speakerphone** (accelerometer + proximity when laid flat face-up), accelerometer flip-face-down ringer silencing during ringing, plus offline on-device `TextToSpeech` caller ID announcement (`Never` default, `Headset only`, `Always`).
    - Dual-SIM account chooser, per-contact preferred SIM auto-selection, **Saved IVR Action Pills** for one-tap DTMF sequences, **In-Call Quick Scratchpad** (`Note`), and proximity screen-off lock when held to ear.
    - Full IVR Keypad mode with serialized non-overlapping DTMF tone queue, local audible DTMF + haptic feedback, `ABC`–`WXYZ` dial-by-name sublabels, concurrent **Mute** and **Speaker / Audio route** controls, **Paste & send** for SMS OTPs/account numbers, and `"Send IVR tones?"` confirmation dialogs for `;` post-dial extensions.
    - Ongoing call controls: live timer, Mute, DTMF Keypad, Speaker/Bluetooth/Headset audio routing, Hold/Resume, Swap, Merge Conference, Add Call, and End Call.
  - **On-Device Call Insights & MyPhone Vault Backup:** Offline monthly **Call Insights** (Dual-SIM talk minutes & counts, blocked/spam trends by pattern & hour, top contacts) and one-file **MyPhone Vault** SAF `.json` backup/restore across rules, IVR shortcuts, call notes, speed-dials, preferred SIMs, spam reputation, cadences, callback reminders, local contacts, and settings.
  - **Cohesive UI/UX Design System, Typography & Visual Refinement:** 100% offline Material 3 Expressive typography hierarchy (`MyPhoneTypography`) with OpenType tabular lining figures (`tnum`) for jitter-free timers, timestamps, dialpad numerals, and stats; unified `MyPhoneSpacing` (`Spacing.kt`), `MyPhoneShapes`, reusable `DesignSystemComponents` (`EmptyStatePlaceholder`, `SectionOverlineHeader`, `StatusPillBadge`, `tactilePress` micro-interactions, and finite tab/action transitions), deliberate Dark & Light slate/surface tonal progression, semantic call/spam colors, ringed tonal `ContactAvatar` styling, polished empty & no-results states, and `360x640`-compatible dialpad & pure-`#FFFFFF` in-call refinement.
  - **100% Offline Google Workspace & Android OS Integrations (Zero `INTERNET` Permission):**
    - **Google Calendar:** Local `CalendarContract` meeting context chip on incoming/ongoing Call Context Cards, busy-meeting smart decline SMS response, and **Next Meeting Dial-In** card parsing Meet/Zoom/Teams/Webex bridges + DTMF PINs (`ConferenceBridgeParser`).
    - **Google Meet, Tasks & Keep:** One-tap **Video Call (Meet)** (`com.google.android.apps.tachyon`) from Contacts, Recents, and `InCallScreen`, plus a dismissible **Post-Call Follow-Up** card routing call notes and follow-ups directly to **Google Tasks**, **Google Keep**, or the system chooser.
    - **Google Docs & Google Sheets Exports:** Compile Markdown/HTML **Contact Call Dossiers** (`CallDossierFormatter`) for **Google Docs** or SAF `.md` Drive saving, and export filtered call logs (including billable minutes & SIM slots) as RFC-4180 `.csv` via `CallLogCsvExporter` for **Google Sheets**.
    - **System Apps & Android Surfaces:** Floating text selection `"Dial / Chat"` (`ACTION_PROCESS_TEXT`), Contact/In-Call **Maps `geo:`** navigation chip, 1-tap **Follow-Up Email (`mailto:`)**, In-Call **Clock Timer (`AlarmClock.ACTION_SET_TIMER`)** presets, clipboard-assisted **UPI / Pay Number**, Quick Settings **Spam Shield Tile (`TileService`)** with 60-minute Strict Focus Shield mode, **Speed Dial** & **Follow-Up** Home Screen widgets (`AppWidgetProvider`), and dynamic launcher shortcuts (`ShortcutManagerCompat`).
    - **WhatsApp, Gemini, Clock Time-Zone Guard & Google Lens Integrations:** Decline incoming calls directly via **WhatsApp / WhatsApp Business** (`com.whatsapp` / `com.whatsapp.w4b`) with quick templates, 1-tap VoIP/video escalation, and `FileProvider` `.vcf` vCard sharing (`VCardCodec`); hand off call notes, voicemail transcripts, meeting prep, and anonymized scam checks to **Google Gemini** (`GeminiPromptHelper`); schedule audible **Clock Alarms** (`AlarmClock.ACTION_SET_ALARM`) alongside callbacks or off-hours international numbers (`CountryTimeZoneResolver` "Set 9 AM Alarm" guard); and launch **Google Lens** or share scanned cards/files into `ShareImportActivity` (`BusinessCardOcrParser` + `VCardCodec`) with pre-filled save, dial, and WhatsApp actions.
    - **v1.12.0 Productivity & Convenience Suite (100% Offline):** Contact UPI IDs + offline Receive UPI QR (`ReceiveUpiQrDialog`), Smart Dual-SIM Auto-Routing rules (`SimRoutingEvaluator`), Pre-Call Context Reason/Urgency (`PreCallContextHelper`), Voice Call Memos (`VoiceNotesRepository` / `VoiceNoteRecorderController`), Headset Auto-Answer & Raise-to-Ear Earpiece Switch (`HeadsetAutoAnswerController` / `RaiseToEarDetector`), Contact Tags & Filter Chips (`ContactTagsRepository`), Contact Duplicate & E.164 Hygiene (`ContactHygieneAnalyzer`), Offline Helpline IVR Quick-Directory (`HelplineIvrDirectory`), Strict Focus Shield Saved-Contact Reply (`FocusShieldReplyHelper`), and Temporary Block Whitelist ("Allow for 30m").
  - **Settings:** Blocked numbers & wildcard rules, Spam protection mode, Repeat-caller & schedule mode controls, Hide blocked/spam from All Recents toggle, Call Insights shortcut, Full MyPhone Vault export/import, Vibrate on call connect & Desk Auto-Speakerphone toggles, Flip-to-Silence & offline Caller ID announcer, Speed-Dial (`2`–`9`) contact-picker manager, Caller ID & spam, Theme (System / Light / Dark + Material You dynamic color with clean fallback on non-Pixel skins), Contact sort order, Dialpad tones & haptics, Quick responses, Voicemail number, Calling accounts (with OEM fallback intents), Device & background reliability, and About (synced version & build number).

## Building, Testing, & Releasing
```bash
# Run all 321 unit, integration, and Robolectric Compose UI gesture, pixel-render & file-picker tests
./gradlew testDebugUnitTest

# Build and verify aligned/signed APK matching version.properties
./scripts/publish-release.sh

# Bump version.properties, commit, then tag & publish a synced GitHub Release:
./scripts/publish-release.sh --publish
```
