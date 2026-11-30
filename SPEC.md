<!-- spec-baseline-commit: 1a29df02ec02896332556ade8910f16cd4da935c -->
# MyPhone — Technical Specification

> **Repository:** `/home/dastoor/Projects/MyPhone` (`https://github.com/ddastoor/MyPhone.git`)  
> **Application Package / ID:** `com.myphone.dialer` | **App Label:** `MyPhone`  
> **Synced Version:** `1.5.0` (`VERSION_CODE = 9`)

## Table of Contents
1. [System Overview & Purpose](#1-system-overview--purpose)
2. [Tech Stack, Runtime & Dependencies](#2-tech-stack-runtime--dependencies)
3. [Repository Structure & Module Inventory](#3-repository-structure--module-inventory)
4. [System Architecture & Execution Lifecycle](#4-system-architecture--execution-lifecycle)
5. [Data Architecture, Schemas & State Management](#5-data-architecture-schemas--state-management)
6. [Interfaces, APIs, Routes, CLI & UI Surface](#6-interfaces-apis-routes-cli--ui-surface)
7. [Core Domain Logic, Algorithms & Workflows](#7-core-domain-logic-algorithms--workflows)
8. [Authentication, Authorization & Security Controls](#8-authentication-authorization--security-controls)
9. [External Integrations & Third-Party Services](#9-external-integrations--third-party-services)
10. [Configuration, Environment Variables & Feature Flags](#10-configuration-environment-variables--feature-flags)
11. [Error Handling, Resilience & Observability](#11-error-handling-resilience--observability)
12. [Build, Tooling, Testing & CI/CD Pipeline](#12-build-tooling-testing--cicd-pipeline)
13. [Known Constraints, Quirk Behaviors & Technical Debt](#13-known-constraints-quirk-behaviors--technical-debt)

---

## 1. System Overview & Purpose

### Problem Solved & System Boundaries
`MyPhone` (installed label `MyPhone`, Android application ID `com.myphone.dialer`) is a standalone, single-process, offline-first Android default Phone application (`RoleManager.ROLE_DIALER`) written in Kotlin and Jetpack Compose for private device installation as a signed APK. It replicates standard Google Phone dialer and active-call capabilities across India (`+91`, `0`-trunk STD, `140*`/`1600*` telemarketer prefixes) and 65+ international numbering regions while adding configurable wildcard call blocking (`*` zero or more digits, `?` exact single digit), one-tap Smart Series Blocker presets with live recent-call and saved-contact impact previews, optional 3-minute repeat-caller breakthrough and scheduled enforcement (`Strictly All` 24/7 default, `Night Hours`, `Work Hours`, `Custom`), file-based JSON rule backup/restore via Android Storage Access Framework (SAF), Interactive Voice Response (IVR) DTMF sequencing with saved per-contact IVR action pills, zero-permission accelerometer Flip-to-Silence and offline `TextToSpeech` caller ID announcements, in-call quick scratchpad notes pinned to call history and search, long-press `2`–`9` speed dial, pure-Kotlin zero-network `VCARD 3.0` QR code contact sharing, `MediaPlayer` voicemail audio with simulated scrubber fallback, active SIM badges and per-contact preferred Dual-SIM account routing, anti-pocket-pickup swipe call answering, and cross-OEM compatibility across Pixel and non-Pixel Android 10–16+ devices (`minSdk = 29`, `targetSdk = 36`).

- **In-Boundary Components:**
  - Android Telecom & device hardware integration (`InCallService`, `CallScreeningService`, `NotificationCompat.CallStyle`, Dual-SIM account resolver + per-contact preferred SIM routing, `SensorManager` accelerometer `FlipToSilenceDetector`, offline `TextToSpeech` `CallerIdAnnouncer`, `MediaPlayer` `VoicemailAudioPlayer`, proximity screen-off wake lock, API 34+ `CallEndpoint` routing with `CallAudioState` fallback).
  - Pure Kotlin domain engines (`PhoneNumberNormalizer`, `WildcardPhoneMatcher`, `SmartBlockPresetGenerator`, `CallBlockingEvaluator`, `T9DialerSearchEngine`, `CallLogGrouper`, `DialUriBuilder`, `QrCodeGenerator`).
  - On-device persistence (`SQLiteOpenHelper` database `myphone_dialer.db` v2 with 9 tables + Jetpack `DataStore` preferences `myphone_settings` with 19 keys).
  - System provider bridges (`ContactsContract`, `CallLog.Calls`, `VoicemailContract`, `BlockedNumberContract`, SAF document URIs).
  - Single-activity Compose UI (`MainActivity`) and dedicated lock-screen-capable pure-white Compose call UI (`InCallActivity`).
- **Out-of-Boundary / Absent:**
  - Zero network calls, HTTP/gRPC/WebSocket servers, remote databases, push messaging services, analytics SDKs, or cloud authentication (`INTERNET` permission is not declared in `AndroidManifest.xml`).

### Execution Model
- **Client Runtime:** Single Android OS process (`com.myphone.dialer`) hosting two Compose activities (`MainActivity`, `InCallActivity`), two OS-bound Telecom services (`PhoneInCallService` with `foregroundServiceType="phoneCall"`, `PhoneCallScreeningService`), and one internal notification action `BroadcastReceiver` (`CallNotificationActionReceiver`).
- **Automated Startup Role Prompt:** On first launch (and whenever `DefaultDialerHelper.isDefaultDialer` is `false`), `MainActivity` automatically launches the system Default Phone App chooser (`RoleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)` or `TelecomManager.ACTION_CHANGE_DEFAULT_DIALER` fallback).

---

## 2. Tech Stack, Runtime & Dependencies

### Core Toolchain & SDK Targets
| Component | Version / Value | Source of Truth | Notes |
| :--- | :--- | :--- | :--- |
| Gradle Wrapper | `9.1.0` (`gradle-9.1.0-bin.zip`) | `gradle/wrapper/gradle-wrapper.properties` | SHA-256 verified wrapper distribution; configuration cache enabled |
| Android Gradle Plugin (AGP) | `9.0.1` | `gradle/libs.versions.toml` | Uses AGP 9 built-in Kotlin compilation (`org.jetbrains.kotlin.android` is omitted) |
| Kotlin | `2.3.20` | `gradle/libs.versions.toml` | `jvmToolchain(17)` configured in `app/build.gradle.kts` |
| Java Bytecode Target | `JavaVersion.VERSION_17` | `app/build.gradle.kts` | `sourceCompatibility` and `targetCompatibility` set to Java 17 |
| Foojay Toolchain Plugin | `1.0.0` | `settings.gradle.kts` | `org.gradle.toolchains.foojay-resolver-convention` |
| Compile SDK / Target SDK | `36` (Android 16) | `app/build.gradle.kts` | `aapt2` reports `platformBuildVersionCode='36'` |
| Min SDK | `29` (Android 10) | `app/build.gradle.kts` | Enables `RoleManager.ROLE_DIALER` and `CallScreeningService` across OEMs |
| Jetpack Compose BOM | `2026.03.01` | `gradle/libs.versions.toml` | Manages Compose UI, Material 3, tooling, and test artifact versions |
| R8 / ProGuard | Enabled in `release` | `app/build.gradle.kts` | `isMinifyEnabled = true`, `isShrinkResources = true`, `proguard-rules.pro` |

### Gradle Plugins & Library Dependencies Inventory
All dependency versions are declared centrally in `gradle/libs.versions.toml` and applied in `build.gradle.kts` / `app/build.gradle.kts`:

| Artifact / Plugin Alias | Coordinates / Plugin ID | Version | Scope | Concrete Codebase Role |
| :--- | :--- | :--- | :--- | :--- |
| `android-application` | `com.android.application` | `9.0.1` | Gradle plugin | Compiles Android APK, Kotlin sources, and resources (`app` module) |
| `compose-compiler` | `org.jetbrains.kotlin.plugin.compose` | `2.3.20` | Gradle plugin | Compiles `@Composable` functions for Kotlin 2.3 |
| `kotlin-serialization` | `org.jetbrains.kotlin.plugin.serialization` | `2.3.20` | Gradle plugin | Generates `KSerializer` classes for `@Serializable` DTOs and string lists |
| `androidx-core-ktx` | `androidx.core:core-ktx` | `1.18.0` | `implementation` | `ContextCompat`, `NotificationCompat.CallStyle`, `ServiceCompat`, `BundleCompat`, `Person` |
| `androidx-lifecycle-runtime-ktx` | `androidx.lifecycle:lifecycle-runtime-ktx` | `2.10.0` | `implementation` | `Lifecycle`, `LifecycleEventObserver` (`MainActivity`) |
| `androidx-lifecycle-runtime-compose` | `androidx.lifecycle:lifecycle-runtime-compose` | `2.10.0` | `implementation` | `LocalLifecycleOwner` (`MainActivity`) |
| `androidx-lifecycle-viewmodel-compose` | `androidx.lifecycle:lifecycle-viewmodel-compose` | `2.10.0` | `implementation` | `AndroidViewModel` / `viewModelScope` in `MainViewModel` |
| `androidx-activity-compose` | `androidx.activity:activity-compose` | `1.13.0` | `implementation` | `setContent`, `enableEdgeToEdge`, `rememberLauncherForActivityResult`, `BackHandler` |
| `androidx-datastore-preferences` | `androidx.datastore:datastore-preferences` | `1.1.7` | `implementation` | `myphone_settings` Preferences DataStore in `SettingsRepository` |
| `kotlinx-serialization-json` | `org.jetbrains.kotlinx:kotlinx-serialization-json` | `1.8.1` | `implementation` | Block rule JSON export/import and `quick_responses_json` DataStore codec |
| `androidx-compose-bom` | `androidx.compose:compose-bom` | `2026.03.01` | BOM platform | Aligns Compose runtime, UI, foundation, animation, and test artifacts |
| `androidx-compose-ui` | `androidx.compose.ui:ui` | BOM | `implementation` | Core Compose layout, pointer gestures, clipboard, modifiers |
| `androidx-compose-ui-tooling-preview` | `androidx.compose.ui:ui-tooling-preview` | BOM | `implementation` | Preview annotations library (declared; zero `@Preview` functions currently exist) |
| `androidx-compose-ui-tooling` | `androidx.compose.ui:ui-tooling` | BOM | `debugImplementation` | Debug inspector/preview tooling |
| `androidx-compose-material3` | `androidx.compose.material3:material3` | BOM | `implementation` | Material 3 scaffolds, top bars, sheets, dialogs, chips, dynamic color schemes |
| `androidx-compose-material-icons-extended` | `androidx.compose.material:material-icons-extended` | `1.7.8` | `implementation` | Vector Material Rounded icons across tabs, dialpad, settings, and in-call grid |
| `androidx-navigation3-runtime` | `androidx.navigation3:navigation3-runtime` | `1.0.1` | `implementation` | Declared in `app/build.gradle.kts`; unused in `src/main` (state-enum navigation used instead) |
| `androidx-navigation3-ui` | `androidx.navigation3:navigation3-ui` | `1.0.1` | `implementation` | Declared in `app/build.gradle.kts`; unused in `src/main` |
| `androidx-lifecycle-viewmodel-navigation3` | `androidx.lifecycle:lifecycle-viewmodel-navigation3` | `2.10.0` | `implementation` | Declared in `app/build.gradle.kts`; unused in `src/main` |
| `junit` | `junit:junit` | `4.13.2` | `testImplementation` | Unit test runner & assertions across all 18 test suites |
| `kotlinx-coroutines-test` | `org.jetbrains.kotlinx:kotlinx-coroutines-test` | `1.10.2` | `testImplementation` | `runTest` in `BlockedNumbersRepositoryTest` |
| `robolectric` | `org.robolectric:robolectric` | `4.16.1` | `testImplementation` | Android SDK 34 JVM simulation (`ShadowRoleManager`, `ShadowContentResolver`, `ShadowPowerManager`) |
| `androidx-test-core` | `androidx.test:core` | `1.7.0` | `test` / `androidTest` | `ApplicationProvider`, `ActivityScenario` |
| `androidx-test-ext-junit` | `androidx.test.ext:junit` | `1.3.0` | `test` / `androidTest` | Declared AndroidJUnit4 extensions |
| `androidx-compose-ui-test-junit4` | `androidx.compose.ui:ui-test-junit4` | BOM | `test` / `androidTest` | `createComposeRule`, `createEmptyComposeRule`, semantics & swipe injection |
| `androidx-compose-ui-test-manifest` | `androidx.compose.ui:ui-test-manifest` | BOM | `debugImplementation` | Empty test Activity manifest entry for Compose UI tests |
| `androidx-test-runner` | `androidx.test:runner` | `1.7.0` | `androidTestImplementation` | `AndroidJUnitRunner` (`androidTest` directory does not exist in repo) |
| `androidx-test-espresso-core` | `androidx.test.espresso:espresso-core` | `3.7.0` | `androidTestImplementation` | Declared instrumented test dependency (unused) |

---

## 3. Repository Structure & Module Inventory

### Non-Ignored Directory Tree
```text
/home/dastoor/Projects/MyPhone
├── .gitignore
├── .syncpoint/
│   ├── runtime-snapshot.txt
│   └── artifacts/
│       ├── learning_proposal.md
│       ├── orchestrate.py
│       ├── orchestrate_app_label.py
│       ├── orchestrate_v150_features.py
│       ├── orchestrate_white_incall.py
│       └── resume_v150_phase4_loop.py
├── AGENTS.md
├── README.md
├── SPEC.md
├── SYNCPOINT.md
├── build.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
├── settings.gradle.kts
├── version.properties
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties
├── scripts/
│   └── publish-release.sh
└── app/
    ├── .gitignore
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── kotlin/com/myphone/dialer/
        │   │   ├── MainActivity.kt
        │   │   ├── MyPhoneApplication.kt
        │   │   ├── data/
        │   │   │   ├── BlockedNumbersRepository.kt
        │   │   │   ├── CallLogRepository.kt
        │   │   │   ├── CallNotesRepository.kt
        │   │   │   ├── ContactsRepository.kt
        │   │   │   ├── IvrShortcutsRepository.kt
        │   │   │   ├── PreferredSimRepository.kt
        │   │   │   ├── SettingsRepository.kt
        │   │   │   ├── SpeedDialRepository.kt
        │   │   │   ├── VoicemailRepository.kt
        │   │   │   └── db/AppDatabaseHelper.kt
        │   │   ├── domain/
        │   │   │   ├── blocking/
        │   │   │   │   ├── CallBlockingEvaluator.kt
        │   │   │   │   ├── PhoneNumberNormalizer.kt
        │   │   │   │   ├── SmartBlockPresetGenerator.kt
        │   │   │   │   └── WildcardPhoneMatcher.kt
        │   │   │   ├── calllog/CallLogGrouper.kt
        │   │   │   ├── qr/QrCodeGenerator.kt
        │   │   │   ├── search/T9DialerSearchEngine.kt
        │   │   │   └── telecom/DialUriBuilder.kt
        │   │   ├── telecom/
        │   │   │   ├── Api34CallEndpointHelper.kt
        │   │   │   ├── CallManager.kt
        │   │   │   ├── CallNotificationActionReceiver.kt
        │   │   │   ├── CallNotificationManager.kt
        │   │   │   ├── CallerIdAnnouncer.kt
        │   │   │   ├── DefaultDialerHelper.kt
        │   │   │   ├── DialerCallController.kt
        │   │   │   ├── FlipToSilenceDetector.kt
        │   │   │   ├── PhoneCallScreeningService.kt
        │   │   │   ├── PhoneInCallService.kt
        │   │   │   └── VoicemailAudioPlayer.kt
        │   │   └── ui/
        │   │       ├── MainPhoneScreen.kt
        │   │       ├── MainViewModel.kt
        │   │       ├── blocking/
        │   │       │   ├── BlockedNumbersScreen.kt
        │   │       │   └── SmartSeriesBlockerDialog.kt
        │   │       ├── components/ContactAvatar.kt
        │   │       ├── dialpad/DialpadSheet.kt
        │   │       ├── incall/InCallActivity.kt
        │   │       ├── incall/InCallScreen.kt
        │   │       ├── settings/SettingsScreen.kt
        │   │       ├── tabs/
        │   │       │   ├── ContactsScreen.kt
        │   │       │   ├── FavoritesScreen.kt
        │   │       │   ├── RecentsScreen.kt
        │   │       │   └── VoicemailScreen.kt
        │   │       └── theme/
        │   │           ├── Color.kt
        │   │           ├── Theme.kt
        │   │           └── Type.kt
        │   └── res/
        │       ├── drawable/{ic_launcher_background.xml,ic_launcher_foreground.xml,ic_phone_notification.xml}
        │       ├── mipmap-anydpi-v26/{ic_launcher.xml,ic_launcher_round.xml}
        │       ├── mipmap-hdpi/{ic_launcher.webp,ic_launcher_round.webp}
        │       ├── mipmap-mdpi/{ic_launcher.webp,ic_launcher_round.webp}
        │       ├── mipmap-xhdpi/{ic_launcher.webp,ic_launcher_round.webp}
        │       ├── mipmap-xxhdpi/{ic_launcher.webp,ic_launcher_round.webp}
        │       ├── mipmap-xxxhdpi/{ic_launcher.webp,ic_launcher_round.webp}
        │       ├── values/{strings.xml,themes.xml}
        │       └── xml/{backup_rules.xml,data_extraction_rules.xml}
        └── test/kotlin/com/myphone/dialer/
            ├── MainActivityDefaultDialerLaunchTest.kt
            ├── data/{BlockedNumbersRepositoryTest.kt,ContactsAndCallLogRepositoryTest.kt,FeatureRepositoriesUpgradeTest.kt}
            ├── domain/blocking/{BlockingScheduleAndRepeatCallerTest.kt,CallBlockingEvaluatorTest.kt,SmartBlockPresetGeneratorTest.kt,WildcardPhoneMatcherTest.kt}
            ├── domain/calllog/CallLogGrouperTest.kt
            ├── domain/qr/QrCodeGeneratorTest.kt
            ├── domain/search/T9DialerSearchEngineTest.kt
            ├── telecom/{CallBlockingServiceIntegrationTest.kt,DefaultDialerAndCompatibilityTest.kt,FlipToSilenceAndCallerIdAnnouncerTest.kt}
            └── ui/{ComposeUiScreensTest.kt,InCallScreenPixelRenderTest.kt,NewFeaturesUiTest.kt,NonPixelCompatibilityUiTest.kt}
```

### Complete File-by-File Responsibility Inventory
Every tracked non-ignored file in the repository is enumerated below:

| Path | Role & Responsibility |
| :--- | :--- |
| `.gitignore` | Excludes IDE files, `.gradle`, `local.properties`, `keystore/`, `*.apk`, `*.idsig`, `/dist`, `/build`, `/captures`, `.cxx` |
| `.syncpoint/runtime-snapshot.txt` | Sanitized Linux runtime, git, socket, and user-systemd snapshot archived at end-of-session handoff |
| `.syncpoint/artifacts/{learning_proposal.md,orchestrate.py,orchestrate_app_label.py,orchestrate_v150_features.py,orchestrate_white_incall.py,resume_v150_phase4_loop.py}` | Archived session rule proposal and `run_workflow` orchestration scripts saved by `/make-syncpoint` |
| `AGENTS.md` | Workspace-scoped automation rule mandating version bump, `publish-release.sh` verification, commit, push, and GitHub Release after project code/UI/resource/build changes |
| `README.md` | Project overview, install steps, feature catalog, and synced release instructions (`v1.5.0`, 119 tests) |
| `SPEC.md` | Exhaustive code-verified repository technical specification anchored via line-1 `spec-baseline-commit` SHA marker |
| `SYNCPOINT.md` | End-of-session handoff checkpoint capturing verified session history, runtime state, constraints, and next steps |
| `build.gradle.kts` | Top-level Gradle plugin declarations (`android.application`, `compose.compiler`, `kotlin.serialization`) |
| `settings.gradle.kts` | Configures Google, Maven Central, and Gradle Plugin Portal repositories, Foojay resolver, root project `Phone`, and `:app` module |
| `gradle.properties` | Configures JVM heap (`-Xmx2048m`), build cache, configuration cache, AndroidX, official Kotlin style, and `nonTransitiveRClass` |
| `version.properties` | Single source of truth for app versioning (`VERSION_NAME=1.5.0`, `VERSION_CODE=9`) |
| `gradle/libs.versions.toml` | Version catalog declaring all plugins and library dependencies |
| `gradlew` / `gradlew.bat` | Unix and Windows Gradle `9.1.0` wrapper scripts |
| `gradle/wrapper/gradle-wrapper.jar` / `gradle-wrapper.properties` | Gradle wrapper binary and checksum-validated distribution config |
| `scripts/publish-release.sh` | Automated test, release build, 16 KB `zipalign`, v1/v2/v3 `apksigner` signing, `aapt2` metadata validation, and optional `--publish` GitHub Release script |
| `app/.gitignore` | Ignores `app/build` |
| `app/build.gradle.kts` | Android `:app` module build config (`com.myphone.dialer`, `minSdk 29`, `targetSdk/compileSdk 36`, `releasePrivate` signing, R8 shrinking, 2048 MB test heap) |
| `app/proguard-rules.pro` | R8 keep rules preserving `com.myphone.dialer.**`, annotations/signatures, and `kotlinx.serialization` companion/serializer reflection targets |
| `app/src/main/AndroidManifest.xml` | Declares 18 permissions, `MyPhoneApplication` (`android:label="@string/app_name"` -> `"MyPhone"`, `@style/Theme.Phone`), `MainActivity` (`android:label="@string/app_name"`, `MAIN`, `DIAL`, `VIEW`, `CALL_BUTTON`), `InCallActivity` (`@style/Theme.Phone.InCall`), `PhoneInCallService`, `PhoneCallScreeningService`, `CallNotificationActionReceiver` |
| `app/src/main/kotlin/com/myphone/dialer/MyPhoneApplication.kt` | Defines `AppContainer` manual DI graph (constructing database, settings, blocked rules, contacts, IVR shortcuts, call notes, speed dials, preferred SIMs, call logs, and voicemails) and initializes notification channels |
| `app/src/main/kotlin/com/myphone/dialer/MainActivity.kt` | Main launcher/dialer activity handling `ROLE_DIALER` prompt on launch, runtime permission prompts, deep-link `tel:`/`CALL_BUTTON`/`calls` intents, and hosting `MainPhoneScreen` |
| `app/src/main/kotlin/com/myphone/dialer/data/db/AppDatabaseHelper.kt` | `SQLiteOpenHelper` (`myphone_dialer.db`, v2) creating 9 local tables (`block_rules`, `blocked_call_logs`, `local_contacts`, `local_call_logs` with `sim_label` column upgrade, `local_voicemails`, `ivr_shortcuts`, `call_notes`, `speed_dials`, `preferred_sim_accounts`) and indexes |
| `app/src/main/kotlin/com/myphone/dialer/data/SettingsRepository.kt` | Jetpack DataStore (`myphone_settings`) repository managing 19 typed user preferences (including `allow_repeat_caller_breakthrough`, `blocking_schedule_mode`, custom schedule minutes, `flip_to_silence_enabled`, and `caller_id_announcer_mode`) with reactive `StateFlow` and synchronous `readSnapshotBlocking()` |
| `app/src/main/kotlin/com/myphone/dialer/data/BlockedNumbersRepository.kt` | Manages wildcard/exact blocking rules, `BlockedNumberContract` sync for exact rules, blocked audit logs, 4s deduplication check, 3-minute `isRecentRepeatCaller` breakthrough check across blocked/local/system logs, schedule-aware incoming evaluation, and JSON string/stream/file/SAF-URI export & import |
| `app/src/main/kotlin/com/myphone/dialer/data/ContactsRepository.kt` | Merges OS `ContactsContract` contacts (observed via `ContentObserver`) with SQLite `local_contacts` fallback (negative ID namespace) and normalizes number/name lookups |
| `app/src/main/kotlin/com/myphone/dialer/data/CallLogRepository.kt` | Merges OS `CallLog.Calls` (capped at 300 with `PHONE_ACCOUNT_ID`/`COMPONENT_NAME` SIM label resolution), SQLite `local_call_logs` (capped at 200 with `sim_label`), `blocked_call_logs` (3-second deduplication window), and pinned `CallNotesRepository` notes |
| `app/src/main/kotlin/com/myphone/dialer/data/CallNotesRepository.kt` | SQLite `call_notes` CRUD supporting live in-call session notes, explicit call-log entry binding, 1-to-1 temporal + normalized number resolution (`30`-minute window), and text/number note search |
| `app/src/main/kotlin/com/myphone/dialer/data/IvrShortcutsRepository.kt` | SQLite `ivr_shortcuts` CRUD storing sanitized DTMF sequences (`CallManager.sanitizeDtmfSequence`) and resolving matching shortcuts per phone number using `PhoneNumberNormalizer.numbersMatch` |
| `app/src/main/kotlin/com/myphone/dialer/data/PreferredSimRepository.kt` | SQLite `preferred_sim_accounts` store mapping normalized phone keys to Telecom `PhoneAccountHandle` (`account_id`, `component_name`, `sim_label`) and enumerating `callCapablePhoneAccounts` |
| `app/src/main/kotlin/com/myphone/dialer/data/SpeedDialRepository.kt` | SQLite `speed_dials` store managing long-press quick-dial slots `2`–`9` (`SpeedDialEntry`) with reactive `StateFlow<Map<Int, SpeedDialEntry>>` |
| `app/src/main/kotlin/com/myphone/dialer/data/VoicemailRepository.kt` | Merges OS `VoicemailContract` rows (`DELETED = 0`, extracting `contentUriString` when `HAS_CONTENT != 0`) with SQLite `local_voicemails` and supports mark-read and deletion |
| `app/src/main/kotlin/com/myphone/dialer/domain/blocking/PhoneNumberNormalizer.kt` | Sanitizes URIs/percent-escapes/bidi marks/post-dial tokens, maps 65 ISO-3166 country codes, exports `splitCountryCode`, `normalizeLookupKey`, and `numbersMatch` across national/`+CC`/`0`-trunk forms, expands match candidates, and protects 13 emergency numbers |
| `app/src/main/kotlin/com/myphone/dialer/domain/blocking/WildcardPhoneMatcher.kt` | Validates `*`/`?` patterns, rejects raw regex syntax, flags overly broad patterns, compiles anchored JVM regexes, and executes an `O(N * M)` linear two-pointer glob matcher |
| `app/src/main/kotlin/com/myphone/dialer/domain/blocking/SmartBlockPresetGenerator.kt` | Generates Exact, 4-digit suffix (`????`), and regional series prefix (`+91140*`, `+911600*`, `0`-trunk STD, E.164 `+CC`) blocking presets and computes live non-blocked call-log + saved-contact impact counts |
| `app/src/main/kotlin/com/myphone/dialer/domain/blocking/CallBlockingEvaluator.kt` | Stateless screening policy engine enforcing outgoing/emergency allowlists, `BlockingScheduleMode` (`STRICTLY_ALL`, `NIGHT_HOURS`, `WORK_HOURS`, `CUSTOM`) windows, unknown/private toggle, exact-over-contact precedence, optional repeat-caller breakthrough (`180_000L` ms), optional contact wildcard bypass, and STIR/SHAKEN spam rejection |
| `app/src/main/kotlin/com/myphone/dialer/domain/calllog/CallLogGrouper.kt` | Filters call logs by `RecentsFilter`, defines `CallLogEntry` (`simLabel`, `note`), collapses consecutive calls matching normalized number + `DayBucket` + `CallDirectionType`, and assigns `TODAY` / `YESTERDAY` / `OLDER` buckets |
| `app/src/main/kotlin/com/myphone/dialer/domain/qr/QrCodeGenerator.kt` | Pure-Kotlin zero-network `VCARD 3.0` formatter (`buildVCard30`) and ISO/IEC 18004 QR Code matrix encoder (`Byte` mode, ECC Level `M`, Versions `1`–`15`, GF(256) Reed-Solomon + 8-mask penalty evaluation) |
| `app/src/main/kotlin/com/myphone/dialer/domain/search/T9DialerSearchEngine.kt` | NFD diacritic-stripping T9 digit mapper and scored search ranker (exact number 10, full name 15, word prefix 20, number prefix 25, initials 30, number substring 50, name substring 60, favorite `-5` boost) |
| `app/src/main/kotlin/com/myphone/dialer/domain/telecom/DialUriBuilder.kt` | Encodes `tel:` URIs with `Uri.fromParts` so `#` in USSD/MMI codes stays `%23`, and detects `*#06#` IMEI queries |
| `app/src/main/kotlin/com/myphone/dialer/telecom/DefaultDialerHelper.kt` | Role checks/requests (`ROLE_DIALER`, `ROLE_CALL_SCREENING`), API-level runtime permission list builder, FSI & battery-exemption checks, and OEM-safe settings fallback launchers |
| `app/src/main/kotlin/com/myphone/dialer/telecom/DialerCallController.kt` | Places calls via `TelecomManager.placeCall` attaching per-contact `PreferredSimRepository` `EXTRA_PHONE_ACCOUNT_HANDLE` when configured, falls back to `ACTION_DIAL`, shows dialog for `*#06#`, logs local outgoing calls with `simLabel`, and launches `ACTION_SENDTO` (`smsto:`) intents |
| `app/src/main/kotlin/com/myphone/dialer/telecom/PhoneCallScreeningService.kt` | OS `CallScreeningService` evaluating incoming calls asynchronously in framework thread/callback via `CallBlockingEvaluator` and recording blocks |
| `app/src/main/kotlin/com/myphone/dialer/telecom/PhoneInCallService.kt` | OS `InCallService` (`IN_CALL_SERVICE_RINGING=false` delegating ringing to system `Ringer`), defense-in-depth incoming rejection, foreground `CallStyle` notification management, proximity wake lock management, accelerometer `FlipToSilenceDetector`, offline `CallerIdAnnouncer`, and deduplicated `InCallActivity` launching |
| `app/src/main/kotlin/com/myphone/dialer/telecom/FlipToSilenceDetector.kt` | Accelerometer (`Sensor.TYPE_ACCELEROMETER`) state machine detecting face-up/tilted -> flat face-down transition across 2 samples to silence incoming ringer once per call |
| `app/src/main/kotlin/com/myphone/dialer/telecom/CallerIdAnnouncer.kt` | Offline on-device `TextToSpeech` caller ID announcer (`TtsBackend`, `en-IN` -> default -> `US` fallback, `KEY_FEATURE_NETWORK_SYNTHESIS = "false"`) respecting `CallerIdAnnouncerMode`, headset routing, and `AudioManager.ringerMode` |
| `app/src/main/kotlin/com/myphone/dialer/telecom/VoicemailAudioPlayer.kt` | Safe `MediaPlayer` audio controller supporting Speaker/Earpiece `AudioManager` routing, `150 ms` progress polling, and automatic fallback to simulated progress when no playable URI exists |
| `app/src/main/kotlin/com/myphone/dialer/telecom/CallManager.kt` | Process singleton state coordinator bridging `PhoneInCallService` callbacks and `InCallActivity` via `StateFlow<InCallUiState>`, exposing active `simLabel` and `addedAtMillis`, honoring `PreferredSimRepository` during `STATE_SELECT_PHONE_ACCOUNT`, serialized `dtmfChannel` IVR queue, Dual-SIM account resolver, and 1s active-call timer |
| `app/src/main/kotlin/com/myphone/dialer/telecom/Api34CallEndpointHelper.kt` | `@RequiresApi(34)`-isolated `CallEndpoint` state tracker and `requestCallEndpointChange` router with `CallAudioState` fallback |
| `app/src/main/kotlin/com/myphone/dialer/telecom/CallNotificationManager.kt` | Manages silent `myphone_incoming_call_channel` (`IMPORTANCE_HIGH`), `myphone_ongoing_call_channel` (`IMPORTANCE_DEFAULT`), `myphone_missed_channel`, deletes legacy `myphone_incall_channel`, and builds `NotificationCompat.CallStyle` notifications |
| `app/src/main/kotlin/com/myphone/dialer/telecom/CallNotificationActionReceiver.kt` | Internal `BroadcastReceiver` dispatching notification Answer/Decline/Hangup buttons to `CallManager` |
| `app/src/main/kotlin/com/myphone/dialer/ui/MainViewModel.kt` | `AndroidViewModel` exposing all repository streams (including `ivrShortcutsFlow`, `callNotesFlow`, `speedDialsFlow`, `preferredSimsFlow`), `groupedCallLogs`, `t9DialpadMatches`, `textSearchContacts`, `textSearchCallNotes`, `frequentContacts`, SAF IO-dispatched rule export/import, and setting/shortcut/note/speed-dial/SIM mutations |
| `app/src/main/kotlin/com/myphone/dialer/ui/MainPhoneScreen.kt` | Root Compose UI scaffold with Google Phone search bar (`v${BuildConfig.VERSION_NAME}` badge), 3-dot overflow menu, active-call return pill, `"Set default"` banner, `NavigationBar`, `SearchResultsOverlay` displaying contacts + matching call notes, `DialpadSheet` overlay, and modals |
| `app/src/main/kotlin/com/myphone/dialer/ui/blocking/BlockedNumbersScreen.kt` | Two-tab blocking UI (Rules + Blocked calls), SAF JSON export/import launchers, role status chips, Repeat-Caller Breakthrough switch, Blocking Schedule Mode selector (`Strictly All`, `Night Hours`, `Work Hours`, `Custom` window dialog), live tester, and rule add/edit modal |
| `app/src/main/kotlin/com/myphone/dialer/ui/blocking/SmartSeriesBlockerDialog.kt` | Recents smart blocking dialog showing Exact, last-4-digit `????`, and series `*` preset chips, editable pattern/label fields, live matching recent-call + saved-contact counts, and contact-collision warning |
| `app/src/main/kotlin/com/myphone/dialer/ui/dialpad/DialpadSheet.kt` | Slide-up T9 dialpad with compact-screen adaptation (`<680dp`), `ToneGenerator` DTMF + haptics, speed-dial `2`–`9` badges and long-press dial/assign dialog (`0->+`, `1->voicemail`, `*->,`, `#->;`), clipboard paste, and 2-tap redial |
| `app/src/main/kotlin/com/myphone/dialer/ui/incall/InCallActivity.kt` | Lockscreen-enabled `ComponentActivity` (`@style/Theme.Phone.InCall`) configuring transparent light system bars, pure white window background, `decorView.isForceDarkAllowed = false`, `ThemeMode.LIGHT`, auto-finish, `Note` persistence & saved IVR shortcut injection into `InCallScreen`, and volume-key `silenceRinger()` |
| `app/src/main/kotlin/com/myphone/dialer/ui/incall/InCallScreen.kt` | Pure white (`#FFFFFF`) in-call screen disabling GPU Force-Dark (`hostView.isForceDarkAllowed = false`), showing `simLabel` badge, one-tap saved IVR shortcut pills, compact `Note` scratchpad button + white-surface note dialog, `IncomingCallSwipeBar`, IVR DTMF keypad + Paste & send, and light modal dialogs |
| `app/src/main/kotlin/com/myphone/dialer/ui/settings/SettingsScreen.kt` | Material 3 settings sections including Repeat-Caller Breakthrough toggle, Blocking Schedule Mode (`Strictly All` / `Night Hours` / `Work Hours` / `Custom`), Flip-to-Silence toggle, offline Caller ID Announcer dialog, Speed-Dial (`2`–`9`) editor dialog, Caller ID & Spam, Display, Sounds & calling, Device & background reliability, and About |
| `app/src/main/kotlin/com/myphone/dialer/ui/tabs/FavoritesScreen.kt` | 3-column Favorites grid, Frequents list, and quick-add favorite contact dialog |
| `app/src/main/kotlin/com/myphone/dialer/ui/tabs/RecentsScreen.kt` | Filter chips, `Today`/`Yesterday`/`Older` sections, inline SIM badges and pinned call notes, `SmartSeriesBlockerDialog`, inline call-note editor dialog, expandable call actions, and grouped call-details dialog |
| `app/src/main/kotlin/com/myphone/dialer/ui/tabs/ContactsScreen.kt` | Alphabetical A–Z grouped contacts list, `ContactDetailSheet` modal bottom sheet (IVR shortcut manager, pinned call notes, `"Share QR"` offline `VCARD 3.0` Canvas QR dialog, per-contact preferred SIM selector), and `CreateEditContactDialog` |
| `app/src/main/kotlin/com/myphone/dialer/ui/tabs/VoicemailScreen.kt` | Visual voicemail list, Speaker/Earpiece audio route toggle, `VoicemailAudioPlayer` real playback with simulated `150 ms` scrubber fallback, transcription display, callback & delete actions, and speed-dial voicemail button |
| `app/src/main/kotlin/com/myphone/dialer/ui/components/ContactAvatar.kt` | Exports `ContactAvatar` monogram composable and `PhoneDisplayFormatter` number/timestamp/duration formatter |
| `app/src/main/kotlin/com/myphone/dialer/ui/theme/{Color.kt,Theme.kt,Type.kt}` | Google Blue light/dark Material 3 palettes, dedicated pure-white `InCall*` surface/container/swipe-track/dark-ink tokens (`Color.kt`), API 31+ dynamic color switch, typography scale, and semantic call status colors |
| `app/src/main/res/drawable/*`, `mipmap-*/*`, `values/{strings.xml,themes.xml}`, `xml/{backup_rules.xml,data_extraction_rules.xml}` | Adaptive vector & WebP launcher icons, notification phone vector icon, channel/app strings (`MyPhone`), Force-Dark-disabled `Theme.Phone` and pure-white-window `Theme.Phone.InCall` styles (`themes.xml`), and unreferenced Android backup XML templates |
| `app/src/test/kotlin/com/myphone/dialer/**/*Test.kt` | 18 JUnit + Robolectric + Compose UI test files containing 119 automated tests covering matcher, normalizer, Smart Series Blocker, schedules & repeat-caller breakthrough, offline QR encoder, SQLite v1->v2 migration & repositories, Flip-to-Silence, Caller ID announcer, VoicemailAudioPlayer, telecom services, launch intents, `MyPhone` app/launcher icon label, WCAG AA contrast, Force-Dark opt-out, native `#FFFFFF` pixel rendering, and both Pixel & compact UI viewports |

---

## 4. System Architecture & Execution Lifecycle

### Application Bootstrap & Dependency Graph
`MyPhoneApplication.onCreate()` executes sequentially on process startup:
1. Instantiates `AppContainer(application)`, constructing singletons in dependency order:
   - `databaseHelper = AppDatabaseHelper(application)` (`myphone_dialer.db`, schema v2)
   - `settingsRepository = SettingsRepository(application)` (starts collecting `myphone_settings` DataStore on `CoroutineScope(SupervisorJob() + Dispatchers.IO)`)
   - `blockedNumbersRepository = BlockedNumbersRepository(application, databaseHelper, settingsRepository)` (performs synchronous initial read `refresh()`)
   - `contactsRepository = ContactsRepository(application, databaseHelper)` (registers `ContentObserver` on `ContactsContract.Contacts.CONTENT_URI` if `READ_CONTACTS` is granted, then reads system + local contacts)
   - `ivrShortcutsRepository = IvrShortcutsRepository(databaseHelper)` (loads `ivr_shortcuts`)
   - `callNotesRepository = CallNotesRepository(databaseHelper)` (loads `call_notes`)
   - `speedDialRepository = SpeedDialRepository(databaseHelper)` (loads `speed_dials` for digits `2`–`9`)
   - `preferredSimRepository = PreferredSimRepository(databaseHelper)` (loads `preferred_sim_accounts`)
   - `callLogRepository = CallLogRepository(application, databaseHelper, contactsRepository, blockedNumbersRepository, callNotesRepository)` (registers `ContentObserver` on `CallLog.Calls.CONTENT_URI` if `READ_CALL_LOG` is granted, merges logs, resolves SIM labels, and attaches call notes)
   - `voicemailRepository = VoicemailRepository(application, databaseHelper, contactsRepository)` (reads system + local voicemails)
2. Calls `CallNotificationManager.ensureChannels(this)` to immediately purge legacy sound-enabled `myphone_incall_channel` and ensure silent `CallStyle` channels exist prior to any incoming call.

### Activity & Service Lifecycles
- **`MainActivity`:**
  1. `enableEdgeToEdge()`, parses incoming `Intent` (`ACTION_OPEN_DIALPAD`, `CALL_BUTTON`, `ACTION_DIAL`, `ACTION_VIEW`) into `MainViewModel`.
  2. Observes `settingsFlow`; runs once per saved instance (`rememberSaveable` `hasPromptedDefaultOnLaunch`) via `LaunchedEffect(Unit)`: if `!DefaultDialerHelper.isDefaultDialer(this)`, launches the system `ROLE_DIALER` chooser (`defaultDialerLauncher`), which triggers `requestMissingPermissions()` in its result callback; otherwise calls `requestMissingPermissions()` directly.
  3. Registers a `LifecycleEventObserver` for `ON_RESUME` to invoke `mainViewModel.refreshAll()` whenever the user returns from system settings, role choosers, or other apps.
- **`PhoneCallScreeningService`:** Bound transiently by Android Telecom for `CallScreeningService.SERVICE_INTERFACE` when an incoming call arrives; executes `screenCallValues(rawHandle, isIncoming, presentation, verificationStatus)` and calls `respondToCall(callDetails, response)`.
- **`PhoneInCallService`:** Bound by Android Telecom for `InCallService.SERVICE_INTERFACE` whenever the app holds `ROLE_DIALER` and a call exists:
  - `onCreate()` instantiates `FlipToSilenceDetector(this)` and `CallerIdAnnouncer(this)`, and attaches `this` to `CallManager`.
  - `onCallAdded(call)` checks `call.state == Call.STATE_RINGING && shouldRejectIncomingAtInCallLayer(call)`. If blocked, rejects the call immediately (`Call.REJECT_REASON_UNWANTED` on API 30+, deprecated `reject(false, null)` on API 29) and returns without notifying UI. Otherwise registers the call in `CallManager.onCallAdded(call, applicationContext)`.
  - `onCallStateUpdated(primaryCall)` updates/starts the `FOREGROUND_SERVICE_TYPE_PHONE_CALL` notification (falling back to `NotificationManagerCompat.notify` if `startForeground` throws), auto-launches `InCallActivity` once per call phase (`"${id}:ringing"` or `"${id}:dialing"` via `lastAutoLaunchedKey`), updates `PROXIMITY_SCREEN_OFF_WAKE_LOCK`, and runs `handleRingingHelpers(primaryCall)` to arm/disarm `FlipToSilenceDetector` and invoke offline `CallerIdAnnouncer` while ringing (`onSilenceRinger()` and `onAllCallsEnded()` immediately call `stopRingingHelpers()`).
  - `onDestroy()` clears `lastAutoLaunchedKey`, stops `FlipToSilenceDetector` and `CallerIdAnnouncer`, releases proximity wake lock (`RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY`), and detaches from `CallManager`.
- **`InCallActivity`:** Uses `theme="@style/Theme.Phone.InCall"`, `launchMode="singleInstance"`, `excludeFromRecents="true"`, `showWhenLocked="true"`, `turnScreenOn="true"`. Configures `enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT), navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT))`, sets `window.decorView.isForceDarkAllowed = false` on API 29+ (`Build.VERSION_CODES.Q`), applies `window.setBackgroundDrawable(ColorDrawable(AndroidColor.WHITE))`, pins `MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false)` regardless of the user's dark-theme preference, collects `CallManager.uiState` alongside `ivrShortcutsFlow` and `callNotesFlow` (calling `finish()` via `LaunchedEffect` when `hasActiveOrRingingCall` becomes `false`), and intercepts `KEYCODE_VOLUME_DOWN`/`KEYCODE_VOLUME_UP` during ringing to call `TelecomManager.silenceRinger()`.

### Concurrency & State Synchronization Model
- **UI State Flows (`MainViewModel`):** Combines repository `StateFlow` streams using `combine` + `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())` on the main thread for `groupedCallLogs`, `t9DialpadMatches`, `textSearchContacts`, `textSearchCallNotes`, and `frequentContacts`.
- **Disk & Provider IO (`BlockedNumbersScreen` / `MainViewModel`):** SAF file `exportRulesToUri` and `importRulesFromUri` run inside `withContext(Dispatchers.IO)` triggered from `rememberCoroutineScope()`. SQLite queries in repositories run synchronously inside repository methods invoked on launch/refresh callers; DataStore updates run inside `viewModelScope.launch` and `SettingsRepository`'s `SupervisorJob() + Dispatchers.IO` scope.
- **In-Call Coordinator (`CallManager`):** Uses `CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)`:
  - Serializes all IVR DTMF playback through an unbounded `Channel<Char>` consumer loop (`dtmfChannel`): `,` delays `2000 ms`; valid DTMF chars (`0-9`, `*`, `#`, `A-D`) call `playDtmfTone` for `150 ms`, `stopDtmfTone`, then `65 ms` inter-tone gap.
  - Runs an active-call 1-second timer coroutine (`timerJob`) computing elapsed seconds from `connectTimeMillis`.

### System Topology & Critical Flows (Mermaid)

```mermaid
flowchart TD
    UI["MainActivity & MainPhoneScreen"] --> VM["MainViewModel"]
    VM --> REPOS["Repositories (Contacts, CallLog, Voicemail, BlockedNumbers, Settings, CallNotes, IvrShortcuts, SpeedDial, PreferredSim)"]
    REPOS --> SQLITE["AppDatabaseHelper (myphone_dialer.db v2)"]
    REPOS --> DS["SettingsRepository DataStore (myphone_settings)"]
    REPOS --> SYS["Android Providers (ContactsContract, CallLog, Voicemail, BlockedNumberContract, SAF)"]
    UI --> QR["QrCodeGenerator (Offline VCARD 3.0)"]
    UI --> VMP["VoicemailAudioPlayer (MediaPlayer & Fallback)"]
    SCREEN["PhoneCallScreeningService"] --> REPOS
    SCREEN --> EVAL["CallBlockingEvaluator & WildcardPhoneMatcher"]
    INCALL_SVC["PhoneInCallService"] --> EVAL
    INCALL_SVC --> RING_HELPERS["FlipToSilenceDetector (Sensor) & CallerIdAnnouncer (Offline TTS)"]
    INCALL_SVC --> CM["CallManager Singleton"]
    INCALL_SVC --> NOTIF["CallNotificationManager (Silent CallStyle)"]
    NOTIF --> RCVR["CallNotificationActionReceiver"]
    RCVR --> CM
    CM --> INCALL_UI["InCallActivity & InCallScreen"]
    NOTIF --> INCALL_UI
    DIAL["DialerCallController"] --> REPOS
    DIAL --> TELECOM["Android TelecomManager & System Ringer"]
    TELECOM --> SCREEN
    TELECOM --> INCALL_SVC
```

```mermaid
sequenceDiagram
    participant Net as "Telecom Stack & OS Ringer"
    participant Screen as "PhoneCallScreeningService"
    participant Repo as "BlockedNumbersRepository"
    participant Svc as "PhoneInCallService"
    participant CM as "CallManager"
    participant Notif as "CallNotificationManager"
    participant Act as "InCallActivity"

    Net->>Screen: "onScreenCall(Call.Details)"
    Screen->>Repo: "evaluateIncomingNumber(rawHandle, isSaved, presentation, verification)"
    alt "Blocked (Exact, Wildcard *, ?, Unknown, or Spam)"
        Repo-->>Screen: "BlockDecision.Blocked"
        Screen->>Repo: "recordBlockedCall(rawHandle, decision) if !wasRecentlyBlocked(4s)"
        Screen-->>Net: "respondToCall(disallow=true, reject=true, silence=true, skipNotification=true)"
    else "Allowed (or Emergency / Outgoing)"
        Repo-->>Screen: "BlockDecision.Allowed"
        Screen-->>Net: "respondToCall(disallow=false)"
        Net->>Net: "System Ringer starts continuous looping ringtone (IN_CALL_SERVICE_RINGING=false)"
        Net->>Svc: "onCallAdded(Call in STATE_RINGING)"
        Svc->>Svc: "shouldRejectIncomingAtInCallLayer(Call) defense-in-depth check"
        Svc->>CM: "onCallAdded(Call)"
        CM->>Svc: "onCallStateUpdated(ManagedCallUi)"
        Svc->>Notif: "buildCallNotification(CHANNEL_INCOMING_CALL silent, fullScreenIntent)"
        Svc->>Act: "startActivity(InCallActivity) once per ringing phase"
        Act-->>CM: "User swipes left-to-right -> answerPrimaryCall()"
        CM->>Net: "Call.answer(STATE_AUDIO_ONLY) -> OS stops ringer"
    end
```

```mermaid
stateDiagram-v2
    [*] --> Idle: "trackedCalls empty"
    Idle --> SimSelect: "STATE_SELECT_PHONE_ACCOUNT (Dual-SIM)"
    SimSelect --> Dialing: "selectSimAccount()"
    SimSelect --> Idle: "cancelSimSelection() / disconnect"
    Idle --> Ringing: "STATE_RINGING (Incoming)"
    Idle --> Dialing: "STATE_DIALING / STATE_CONNECTING"
    Ringing --> Active: "answerPrimaryCall() via swipe or CallStyle"
    Ringing --> Idle: "rejectPrimaryCall() via swipe-left or SMS reply"
    Dialing --> Active: "Peer answers (connectTimeMillis set)"
    Dialing --> Idle: "disconnectPrimaryCall()"
    Active --> Holding: "toggleHoldPrimaryCall() -> hold()"
    Holding --> Active: "toggleHoldPrimaryCall() -> unhold() / swapCalls()"
    Active --> Idle: "disconnectPrimaryCall() / onCallRemoved"
    Holding --> Idle: "onCallRemoved"
```

---

## 5. Data Architecture, Schemas & State Management

### SQLite Database (`AppDatabaseHelper`)
- **Database Name:** `myphone_dialer.db` (`AppDatabaseHelper.DEFAULT_DB_NAME`)
- **Schema Version:** `2` (`DATABASE_VERSION = 2`)
- **Migration Strategy:** Non-destructive upgrade: `onUpgrade` invokes `onCreate(db)` using `CREATE TABLE IF NOT EXISTS` / `CREATE INDEX IF NOT EXISTS` to preserve all v1 tables and rows, then runs `ensureColumnExists(db, TABLE_LOCAL_CALL_LOGS, "sim_label", "TEXT")` via `PRAGMA table_info` inspection to add `sim_label` idempotently.
- **Negative ID Partitioning Convention:** `ContactsRepository`, `CallLogRepository`, and `VoicemailRepository` negate local SQLite primary keys (`-id`, and `-1_000_000L - blockedLog.id` for `blocked_call_logs` in `CallLogRepository`) so local records never collide with positive Android OS `ContentProvider` `_ID` values in unified lists.

| Table Name | Column | SQLite Type | Nullability & Constraints | Default Value | Indexes & Purpose |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `block_rules` | `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT` | Auto | Unique rule row identifier |
| `block_rules` | `raw_pattern` | `TEXT` | `NOT NULL` | None | User-entered pattern preserved for UI display & JSON export |
| `block_rules` | `normalized_pattern` | `TEXT` | `NOT NULL UNIQUE` | None | Indexed by `idx_block_rules_norm`; collapsed stars/formatting |
| `block_rules` | `kind` | `TEXT` | `NOT NULL` | None | `RuleKind` enum string (`EXACT` or `WILDCARD`) |
| `block_rules` | `label` | `TEXT` | `NOT NULL` | `''` | Optional descriptive note |
| `block_rules` | `enabled` | `INTEGER` | `NOT NULL` | `1` | Boolean flag (`1` active, `0` paused) |
| `block_rules` | `match_count` | `INTEGER` | `NOT NULL` | `0` | Incremented atomically inside `recordBlockedCall` transaction |
| `block_rules` | `created_at_millis` | `INTEGER` | `NOT NULL` | None | Epoch ms creation timestamp |
| `blocked_call_logs` | `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT` | Auto | Audit row identifier |
| `blocked_call_logs` | `raw_number` | `TEXT` | `NOT NULL` | None | Raw incoming handle or `'Unknown / Private'` |
| `blocked_call_logs` | `normalized_number` | `TEXT` | `NOT NULL` | None | Sanitized handle used by `wasRecentlyBlocked` & `isRecentRepeatCaller` |
| `blocked_call_logs` | `matched_rule_id` | `INTEGER` | Nullable | `NULL` | Logical reference to `block_rules.id` (no SQL FK constraint) |
| `blocked_call_logs` | `matched_pattern` | `TEXT` | Nullable | `NULL` | Snapshot of rule's `rawPattern` at block time |
| `blocked_call_logs` | `reason` | `TEXT` | `NOT NULL` | None | `BlockReason` enum string |
| `blocked_call_logs` | `timestamp_millis` | `INTEGER` | `NOT NULL` | None | Indexed DESC by `idx_blocked_logs_ts` |
| `local_contacts` | `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT` | Auto | Exposed as `-id` in `PhoneContact` |
| `local_contacts` | `display_name` | `TEXT` | `NOT NULL` | None | Indexed by `idx_local_contacts_name` |
| `local_contacts` | `phone_number` | `TEXT` | `NOT NULL` | None | Stored phone string |
| `local_contacts` | `number_type` | `TEXT` | `NOT NULL` | `'Mobile'` | Phone label (`Mobile`, `Work`, `Home`, custom) |
| `local_contacts` | `is_favorite` | `INTEGER` | `NOT NULL` | `0` | Favorite flag (`0`/`1`) |
| `local_contacts` | `email` | `TEXT` | `NOT NULL` | `''` | Optional email address |
| `local_contacts` | `notes` | `TEXT` | `NOT NULL` | `''` | Optional notes text |
| `local_contacts` | `created_at_millis` | `INTEGER` | `NOT NULL` | None | Epoch ms creation timestamp |
| `local_call_logs` | `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT` | Auto | Exposed as `-id` in `CallLogEntry` |
| `local_call_logs` | `number` | `TEXT` | `NOT NULL` | None | Dialed/logged number |
| `local_call_logs` | `cached_name` | `TEXT` | Nullable | `NULL` | Contact display name snapshot |
| `local_call_logs` | `call_type` | `TEXT` | `NOT NULL` | None | `CallDirectionType` enum string |
| `local_call_logs` | `timestamp_millis` | `INTEGER` | `NOT NULL` | None | Indexed DESC by `idx_local_call_logs_ts` |
| `local_call_logs` | `duration_seconds` | `INTEGER` | `NOT NULL` | `0` | Call duration in seconds |
| `local_call_logs` | `block_reason_label` | `TEXT` | Nullable | `NULL` | Reason caption if blocked |
| `local_call_logs` | `sim_label` | `TEXT` | Nullable | `NULL` | Added non-destructively in v2 via `ensureColumnExists` for Dual-SIM badge |
| `local_voicemails` | `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT` | Auto | Exposed as `-id` in `VoicemailItem` |
| `local_voicemails` | `number` | `TEXT` | `NOT NULL` | None | Sender phone number |
| `local_voicemails` | `sender_name` | `TEXT` | Nullable | `NULL` | Optional cached sender display name |
| `local_voicemails` | `timestamp_millis` | `INTEGER` | `NOT NULL` | None | Epoch ms voicemail timestamp |
| `local_voicemails` | `duration_seconds` | `INTEGER` | `NOT NULL` | `0` | Voicemail length in seconds |
| `local_voicemails` | `transcription` | `TEXT` | `NOT NULL` | `''` | Visual voicemail transcript |
| `local_voicemails` | `is_read` | `INTEGER` | `NOT NULL` | `0` | Read status (`0`/`1`) |
| `ivr_shortcuts` | `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT` | Auto | Unique IVR shortcut row identifier |
| `ivr_shortcuts` | `phone_key` | `TEXT` | `NOT NULL` | None | Indexed by `idx_ivr_shortcuts_phone` (`PhoneNumberNormalizer.normalizeLookupKey`) |
| `ivr_shortcuts` | `display_number` | `TEXT` | `NOT NULL` | None | Original display phone number used for `numbersMatch` |
| `ivr_shortcuts` | `label` | `TEXT` | `NOT NULL` | None | Action pill label (e.g., `"Speak to Agent"`) |
| `ivr_shortcuts` | `dtmf_sequence` | `TEXT` | `NOT NULL` | None | Sanitized DTMF / `,` pause string (`CallManager.sanitizeDtmfSequence`) |
| `ivr_shortcuts` | `sort_order` | `INTEGER` | `NOT NULL` | `0` | Display ordering index |
| `ivr_shortcuts` | `created_at_millis` | `INTEGER` | `NOT NULL` | None | Epoch ms creation timestamp |
| `call_notes` | `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT` | Auto | Unique scratchpad note identifier |
| `call_notes` | `call_log_id` | `INTEGER` | Nullable | `NULL` | Indexed by `idx_call_notes_call_id`; explicit binding to `CallLogEntry.id` |
| `call_notes` | `session_key` | `TEXT` | Nullable | `NULL` | Live in-call session identifier (`"${callId}_${addedAtMillis}"`) |
| `call_notes` | `phone_key` | `TEXT` | `NOT NULL` | None | Indexed by `idx_call_notes_phone` (`normalizeLookupKey`) |
| `call_notes` | `display_number` | `TEXT` | `NOT NULL` | None | Original caller number or `"Unknown"` |
| `call_notes` | `note_text` | `TEXT` | `NOT NULL` | None | Scratchpad note body surfaced in Recents, Contacts & Search |
| `call_notes` | `call_timestamp_millis` | `INTEGER` | `NOT NULL` | None | Indexed DESC by `idx_call_notes_ts` for 30-min temporal matching |
| `call_notes` | `updated_at_millis` | `INTEGER` | `NOT NULL` | None | Epoch ms last-modified timestamp |
| `speed_dials` | `digit` | `INTEGER` | `PRIMARY KEY` | None | Speed-dial slot integer `2` through `9` |
| `speed_dials` | `phone_number` | `TEXT` | `NOT NULL` | None | Target phone number to dial on long-press |
| `speed_dials` | `display_label` | `TEXT` | `NOT NULL` | `''` | Optional contact/slot label shown on keypad & settings |
| `speed_dials` | `updated_at_millis` | `INTEGER` | `NOT NULL` | None | Epoch ms last-modified timestamp |
| `preferred_sim_accounts` | `phone_key` | `TEXT` | `PRIMARY KEY` | None | Normalized phone key (`PhoneNumberNormalizer.normalizeLookupKey`) |
| `preferred_sim_accounts` | `display_number` | `TEXT` | `NOT NULL` | None | Original phone number |
| `preferred_sim_accounts` | `account_id` | `TEXT` | `NOT NULL` | None | `PhoneAccountHandle.id` string |
| `preferred_sim_accounts` | `component_name` | `TEXT` | `NOT NULL` | None | Flattened `ComponentName` for `PhoneAccountHandle` reconstruction |
| `preferred_sim_accounts` | `sim_label` | `TEXT` | `NOT NULL` | None | Human-readable SIM label (e.g., `"SIM 2 - Jio"`) |
| `preferred_sim_accounts` | `updated_at_millis` | `INTEGER` | `NOT NULL` | None | Epoch ms last-modified timestamp |

```mermaid
erDiagram
    BLOCK_RULES {
        INTEGER id PK
        TEXT raw_pattern
        TEXT normalized_pattern UK
        TEXT kind
        TEXT label
        INTEGER enabled
        INTEGER match_count
        INTEGER created_at_millis
    }
    BLOCKED_CALL_LOGS {
        INTEGER id PK
        TEXT raw_number
        TEXT normalized_number
        INTEGER matched_rule_id
        TEXT matched_pattern
        TEXT reason
        INTEGER timestamp_millis
    }
    LOCAL_CONTACTS {
        INTEGER id PK
        TEXT display_name
        TEXT phone_number
        TEXT number_type
        INTEGER is_favorite
        TEXT email
        TEXT notes
        INTEGER created_at_millis
    }
    LOCAL_CALL_LOGS {
        INTEGER id PK
        TEXT number
        TEXT cached_name
        TEXT call_type
        INTEGER timestamp_millis
        INTEGER duration_seconds
        TEXT block_reason_label
        TEXT sim_label
    }
    LOCAL_VOICEMAILS {
        INTEGER id PK
        TEXT number
        TEXT sender_name
        INTEGER timestamp_millis
        INTEGER duration_seconds
        TEXT transcription
        INTEGER is_read
    }
    IVR_SHORTCUTS {
        INTEGER id PK
        TEXT phone_key
        TEXT display_number
        TEXT label
        TEXT dtmf_sequence
        INTEGER sort_order
        INTEGER created_at_millis
    }
    CALL_NOTES {
        INTEGER id PK
        INTEGER call_log_id
        TEXT session_key
        TEXT phone_key
        TEXT display_number
        TEXT note_text
        INTEGER call_timestamp_millis
        INTEGER updated_at_millis
    }
    SPEED_DIALS {
        INTEGER digit PK
        TEXT phone_number
        TEXT display_label
        INTEGER updated_at_millis
    }
    PREFERRED_SIM_ACCOUNTS {
        TEXT phone_key PK
        TEXT display_number
        TEXT account_id
        TEXT component_name
        TEXT sim_label
        INTEGER updated_at_millis
    }
    BLOCK_RULES ||--o{ BLOCKED_CALL_LOGS : "logged via matched_rule_id (logical)"
    LOCAL_CALL_LOGS ||--o| CALL_NOTES : "pinned via call_log_id or 30m phone match (logical)"
```

### DataStore Preferences Schema (`SettingsRepository`)
Backed by `preferencesDataStore(name = "myphone_settings")` (`AppSettings` data class):

| Preference Key Constant | DataStore Key Name | Type | Default Value | `AppSettings` Field |
| :--- | :--- | :--- | :--- | :--- |
| `KEY_BLOCK_UNKNOWN_PRIVATE` | `block_unknown_private` | `Boolean` | `false` | `blockUnknownPrivate` |
| `KEY_ALLOW_CONTACTS_BYPASS` | `allow_contacts_bypass_patterns` | `Boolean` | `true` | `allowContactsBypassPatterns` |
| `KEY_FILTER_SPAM` | `filter_suspected_spam` | `Boolean` | `false` | `filterSuspectedSpam` |
| `KEY_CALLER_ID_SPAM` | `show_caller_and_spam_id` | `Boolean` | `true` | `showCallerAndSpamId` |
| `KEY_THEME_MODE` | `theme_mode` | `String` (`ThemeMode.name`) | `"SYSTEM"` (`ThemeMode.SYSTEM`) | `themeMode` |
| `KEY_DYNAMIC_COLOR` | `dynamic_color_enabled` | `Boolean` | `true` | `dynamicColorEnabled` |
| `KEY_SORT_ORDER` | `contact_sort_order` | `String` (`ContactSortOrder.name`) | `"FIRST_NAME"` | `contactSortOrder` |
| `KEY_NAME_FORMAT` | `name_display_format` | `String` (`NameDisplayFormat.name`) | `"FIRST_LAST"` | `nameDisplayFormat` (stored; no active UI toggle yet) |
| `KEY_DIALPAD_TONES` | `dialpad_tones_enabled` | `Boolean` | `true` | `dialpadTonesEnabled` |
| `KEY_VIBRATE_ACTIONS` | `vibrate_on_call_actions` | `Boolean` | `true` | `vibrateOnCallActions` |
| `KEY_VOICEMAIL_NUMBER` | `voicemail_number` | `String` | `"*86"` | `voicemailNumber` (blank coerces to `"*86"`) |
| `KEY_QUICK_RESPONSES` | `quick_responses_json` | `String` (JSON `List<String>`) | 4 default SMS templates | `quickResponses` (blank list resets to `DEFAULT_QUICK_RESPONSES`) |
| `KEY_COUNTRY_ISO_OVERRIDE` | `default_country_iso_override` | `String` | `""` | `defaultCountryIsoOverride` (used in `resolveDefaultCountryIso()` before TM/Locale) |
| `KEY_ALLOW_REPEAT_CALLER` | `allow_repeat_caller_breakthrough` | `Boolean` | `false` | `allowRepeatCallerBreakthrough` |
| `KEY_BLOCKING_SCHEDULE_MODE` | `blocking_schedule_mode` | `String` (`BlockingScheduleMode.name`) | `"STRICTLY_ALL"` | `blockingScheduleMode` |
| `KEY_CUSTOM_SCHEDULE_START` | `custom_schedule_start_minute` | `Int` | `1320` (`22:00`) | `customScheduleStartMinute` (modulo `1440`) |
| `KEY_CUSTOM_SCHEDULE_END` | `custom_schedule_end_minute` | `Int` | `420` (`07:00`) | `customScheduleEndMinute` (modulo `1440`) |
| `KEY_FLIP_TO_SILENCE` | `flip_to_silence_enabled` | `Boolean` | `true` | `flipToSilenceEnabled` |
| `KEY_CALLER_ID_ANNOUNCER_MODE` | `caller_id_announcer_mode` | `String` (`CallerIdAnnouncerMode.name`) | `"NEVER"` | `callerIdAnnouncerMode` |

### Block Rules File Exchange JSON Format (`BlockedNumbersRepository`)
- **Suggested Export Filename:** `"myphone-block-rules.json"` (`BlockedNumbersRepository.DEFAULT_EXPORT_FILENAME`)
- **Json Serializer Settings:** `prettyPrint = true`, `ignoreUnknownKeys = true`, `encodeDefaults = true`
- **Import Size Limit:** `5 * 1024 * 1024` bytes (`5 MB`, `BlockedNumbersRepository.MAX_IMPORT_BYTES`)
- **DTOs:**
  - `ExportedRulesPayload(val version: Int = 1, val rules: List<ExportedRuleDto>)`
  - `ExportedRuleDto(val rawPattern: String, val label: String = "", val enabled: Boolean = true)`

### Core Domain Models, Sealed Interfaces & Enums
- **Blocking Domain (`domain/blocking`):** `RuleKind` (`EXACT`, `WILDCARD`), `PatternValidationResult` (`Valid`, `Invalid`), `BlockingScheduleMode` (`STRICTLY_ALL("Strictly All")`, `NIGHT_HOURS("Night Hours")`, `WORK_HOURS("Work Hours")`, `CUSTOM("Custom")`), `BlockRule`, `BlockingSettings`, `IncomingCallContext`, `BlockReason` (`UNKNOWN_OR_PRIVATE`, `EXACT_RULE`, `WILDCARD_PATTERN`, `SUSPECTED_SPAM`), `BlockDecision` (`Allowed`, `Blocked`), `SmartPresetKind` (`EXACT`, `LAST_4_WILDCARD`, `SERIES_PREFIX`), `SmartBlockPreset`, `SmartBlockImpactPreview`.
- **Call Log & QR Domains (`domain/calllog`, `domain/qr`):** `CallDirectionType` (`INCOMING`, `OUTGOING`, `MISSED`, `REJECTED`, `BLOCKED`, `VOICEMAIL`), `RecentsFilter` (`ALL`, `MISSED`, `CONTACTS`, `BLOCKED`), `DayBucket` (`TODAY`, `YESTERDAY`, `OLDER`), `CallLogEntry` (including `simLabel`, `note`), `GroupedCallLogItem`, `QrMatrix(size, modules)`.
- **Search Domain (`domain/search`):** `SearchableContact`, `T9MatchResult`.
- **Data Models (`data`):** `BlockedCallLog`, `AddRuleResult` (`Success`, `ValidationError`, `Duplicate`), `ImportResult(imported, skippedDuplicates, invalid)`, `ContactPhone`, `PhoneContact`, `VoicemailItem` (including `contentUriString`), `ThemeMode` (`SYSTEM`, `LIGHT`, `DARK`), `ContactSortOrder` (`FIRST_NAME`, `LAST_NAME`), `NameDisplayFormat` (`FIRST_LAST`, `LAST_FIRST`), `CallerIdAnnouncerMode` (`NEVER`, `HEADSET_ONLY`, `ALWAYS`), `AppSettings`, `IvrShortcut`, `CallNote`, `SpeedDialEntry`, `PreferredSimRecord`.
- **Telecom & UI State (`telecom`, `ui`):** `AudioRouteOption` (`EARPIECE("Phone")`, `SPEAKER("Speaker")`, `BLUETOOTH("Bluetooth")`, `WIRED_HEADSET("Headset")`), `SimAccountOption(index, label, description, accountId, componentName)`, `ManagedCallUi` (including `simLabel`, `addedAtMillis`), `InCallUiState`, `TtsBackend`, `PhoneTab` (`FAVORITES`, `RECENTS`, `CONTACTS`, `VOICEMAIL`), `SubDestination` (`NONE`, `BLOCKED_NUMBERS`, `SETTINGS`, `CALL_HISTORY`), `CallNoteSearchResult(note, displayName)`.

---

## 6. Interfaces, APIs, Routes, CLI & UI Surface

### Backend / HTTP Endpoints
- **Not Applicable:** `MyPhone` is an offline Android native application with no HTTP, REST, GraphQL, gRPC, or WebSocket backend endpoints.

### Android Components, Intents, Broadcasts & Notification Channels

| Component | Manifest Exported | Launch / Trigger Contract | Extra / Data Schema & Behavior |
| :--- | :--- | :--- | :--- |
| `.MainActivity` | `true` (`label="@string/app_name"` -> `"MyPhone"`, `singleTop`, `adjustResize`) | `MAIN`/`LAUNCHER`, `DIAL` (empty & `scheme="tel"`), `VIEW` (`scheme="tel"` & `BROWSABLE`, or `mimeType="vnd.android.cursor.dir/calls"`), `CALL_BUTTON`, internal `MainActivity.ACTION_OPEN_DIALPAD` | `tel:` opens `DialpadSheet` prefilled with `schemeSpecificPart`; empty `DIAL` / `CALL_BUTTON` / `ACTION_OPEN_DIALPAD` opens dialpad; `dir/calls` selects `PhoneTab.RECENTS` |
| `.ui.incall.InCallActivity` | `false` (`singleInstance`, `excludeFromRecents="true"`, `showWhenLocked="true"`, `turnScreenOn="true"`, `taskAffinity=""`, `theme="@style/Theme.Phone.InCall"`) | Started via `PhoneInCallService.launchInCallUi()`, `CallNotificationManager` PendingIntent requestCode `0`, or active-call banner in `MainPhoneScreen` | Configures transparent light system bars, pure white `ColorDrawable` window background, `decorView.isForceDarkAllowed = false` (API 29+), and `MyPhoneTheme(ThemeMode.LIGHT, dynamicColor = false)`; displays live `CallManager.uiState`, auto-finishes when no calls remain, and maps hardware volume up/down to `TelecomManager.silenceRinger()` during ringing |
| `.telecom.PhoneInCallService` | `true` (`BIND_INCALL_SERVICE`, `foregroundServiceType="phoneCall"`) | Action `android.telecom.InCallService`; meta-data: `IN_CALL_SERVICE_UI=true`, `IN_CALL_SERVICE_RINGING=false`, `INCLUDE_EXTERNAL_CALLS=true` | Binds active Telecom calls to `CallManager` and manages foreground `CallStyle` notifications (ID `1001`) |
| `.telecom.PhoneCallScreeningService` | `true` (`BIND_SCREENING_SERVICE`) | Action `android.telecom.CallScreeningService` | Screens incoming calls before ringing/UI and returns `CallResponse` |
| `.telecom.CallNotificationActionReceiver` | `false` | PendingIntent broadcasts: `ACTION_ANSWER` (`com.myphone.dialer.action.ANSWER_CALL`, reqCode `1`), `ACTION_DECLINE` (`DECLINE_CALL`, reqCode `2`), `ACTION_HANGUP` (`HANGUP_CALL`, reqCode `3`) | Delegates to `CallManager.answerPrimaryCall()`, `rejectPrimaryCall()`, `disconnectPrimaryCall()` |

**Notification Channels (`CallNotificationManager`):**
- `LEGACY_CHANNEL_INCALL` (`"myphone_incall_channel"`): Explicitly deleted via `nm.deleteNotificationChannel` in `ensureChannels()` so legacy sound-enabled channel audio cannot interfere with Telecom `Ringer`.
- `CHANNEL_INCOMING_CALL` (`"myphone_incoming_call_channel"`): `IMPORTANCE_HIGH`, `setSound(null, null)`, `enableVibration(false)`, `VISIBILITY_PUBLIC`. Used for `Call.STATE_RINGING` with `NotificationCompat.CallStyle.forIncomingCall`, `setFullScreenIntent(contentPendingIntent, true)`, `PRIORITY_MAX`, `setOngoing(true)`, `setOnlyAlertOnce(true)`.
- `CHANNEL_ONGOING_CALL` (`"myphone_ongoing_call_channel"`): `IMPORTANCE_DEFAULT`, `setSound(null, null)`, `enableVibration(false)`, `VISIBILITY_PUBLIC`. Used for active/dialing/holding calls with `NotificationCompat.CallStyle.forOngoingCall`, `PRIORITY_DEFAULT`, no full-screen intent.
- `CHANNEL_MISSED` (`"myphone_missed_channel"`): `IMPORTANCE_DEFAULT` (channel created upfront; missed-call notification posting is delegated to OS Telecom / CallLog rather than custom notifications in the current codebase).

### CLI & Scripts (`scripts/publish-release.sh`)
- **Command:** `./scripts/publish-release.sh [--publish]`
- **Inputs & Env Overrides:** Reads `VERSION_NAME` & `VERSION_CODE` from `version.properties`; uses `ANDROID_HOME` / `ANDROID_SDK_ROOT` (default `$HOME/Android/Sdk`) and optional signing env overrides (`MYPHONE_KEYSTORE`, `MYPHONE_KEY_ALIAS`, `MYPHONE_KEYSTORE_PASS`, `MYPHONE_KEY_PASS`).
- **Behavior & Output Artifacts:**
  1. Executes `./gradlew testDebugUnitTest assembleRelease`.
  2. Locates `app/build/outputs/apk/release/app-release.apk` (fallback `app-release-unsigned.apk`).
  3. Runs 16 KB page alignment: `zipalign -f -P 16 4 <raw> dist/MyPhone-v<VERSION_NAME>.apk`.
  4. If keystore exists, signs v1+v2+v3 (`--min-sdk-version 24`) via `apksigner sign`, then copies to `MyPhone-installable.apk`.
  5. Verifies `aapt2 dump badging` matches `versionCode` & `versionName`, verifies `apksigner verify --min-sdk-version 21 --verbose`, runs `zipalign -c -P 16 4`, prints SHA-256 checksum.
  6. If `--publish` flag is passed: creates annotated git tag `v<VERSION_NAME>`, pushes tag to `origin`, and publishes GitHub Release via `gh release create` attaching `dist/MyPhone-v<VERSION_NAME>.apk`.
- **Exit Codes:** `set -euo pipefail`; exits non-zero if `version.properties`, SDK build-tools, release APK, Gradle tests/build, metadata version match, `apksigner`, `zipalign`, or `gh` fails.

### UI Navigation & Screen Surface

| Destination / Modal | State Trigger (`MainViewModel` / Local State) | Key Interactive Flows & Controls |
| :--- | :--- | :--- |
| Main Shell (`MainPhoneScreen`) | `subDestination == SubDestination.NONE` | Search bar with `"v${BuildConfig.VERSION_NAME}"` clickable badge (opens Settings), 3-dot overflow menu (`Call history`, `Blocked numbers & patterns`, `Settings`), conditional active-call green return banner, conditional `"Set default"` banner, `NavigationBar`, dialpad FAB, overlay `SearchResultsOverlay` showing matching contacts and matching call notes (`CallNoteSearchResult`, `search_note_result_*`) when `searchQuery.isNotBlank()` |
| Tab 1: Favorites (`FavoritesScreen`) | `PhoneTab.FAVORITES` | 3-column grid of `isFavorite` contacts (tap calls, long-press opens `ContactDetailSheet`), Frequents list (top 8 non-favorite contacts ordered by non-blocked call count), empty-state prompt, `"Add to favorites"` modal dialog |
| Tab 2: Recents (`RecentsScreen`) | `PhoneTab.RECENTS` (default tab) | `RecentsFilter` chips (`All`, `Missed`, `Contacts`, `Blocked`), `Today`/`Yesterday`/`Older` headers, inline SIM badge (`recent_sim_badge_*`) & pinned call note banner (`recent_call_note_*`), collapsible call rows revealing `Message`, `Add contact` (when `cachedName` blank), `Block / Pattern` opening `SmartSeriesBlockerDialog` (`smart_blocker_dialog` with preset chips, live recent call + contact impact counts, and contact-match warning), `Note` inline dialog (`recent_note_editor_dialog`), `Details` dialog (up to 8 entries), `Copy`, `Edit`, and `Delete` |
| Tab 3: Contacts (`ContactsScreen`) | `PhoneTab.CONTACTS` | `"Create new contact"` button, alphabetical `A`–`Z` and `#` sections honoring `ContactSortOrder` (`FIRST_NAME` vs `LAST_NAME`), `ContactDetailSheet` (favorite toggle, edit, multi-number SMS/call, `"Share QR"` offline `VCARD 3.0` Canvas QR dialog `contact_qr_dialog`, per-contact preferred SIM selector `contact_preferred_sim_chip`, Saved IVR Action Pills manager `contact_ivr_add_button` + edit/delete, Call Notes editor `contact_notes_section`, last 3 recent calls, Block/Unblock exact number, Delete), `CreateEditContactDialog` |
| Tab 4: Voicemail (`VoicemailScreen`) | `PhoneTab.VOICEMAIL` | Visual voicemail list, `"Dial *86"` / `"Call Voicemail"` button, Speaker/Earpiece audio route toggle (`voicemail_speaker_toggle`), `VoicemailAudioPlayer` real `MediaPlayer` streaming with graceful fallback to simulated `150 ms` progress bar (`voicemail_progress_*`), callback & delete actions, transcription body |
| Overlay: `DialpadSheet` | `dialpadOpen == true` | Live `T9MatchResult` list (top 3 shown), `"Create new contact"`, clipboard paste button when input empty, `0-9/*/#` keypad (`0` long-press `+`, `1` long-press calls `voicemailNumber`, `2`–`9` speed-dial badges `dialpad_speed_dial_badge_*` and long-press dial or assignment dialog `dialpad_speed_dial_assign_dialog`, `*` long-press `,`, `#` long-press `;`), backspace/long-press clear, green Call button (2-tap redial populates `lastOutgoingNumber` when input empty) |
| Sub-view: `BlockedNumbersScreen` | `SubDestination.BLOCKED_NUMBERS` | Two tabs (`Rules (N)`, `Blocked calls (N)`), top-bar SAF buttons (`"Export rules to file"` via `CreateDocument("application/json")`, `"Import rules from file"` via `OpenDocument()`), role status chips, `Unknown`, `Allow saved contacts past wildcards`, & `Allow repeat caller within 3 min` (`blocked_repeat_caller_switch`) switches, `Blocking schedule` selector (`blocked_schedule_strictly_all`, `blocked_schedule_night`, `blocked_schedule_work`, `blocked_schedule_custom` + custom window HH:MM dialog), live `"Test a phone number"` evaluator (`simulate contacts`), rule list with kind badge (`WILDCARD`/`EXACT`), match count, switch, edit/delete buttons, FAB `AddOrEditBlockRuleDialog` with preset chips (`+1800*`, `1800*`, `*9999`, `555????`) & live regex preview |
| Sub-view: `SettingsScreen` | `SubDestination.SETTINGS` | Sections: *Call screening & blocking* (nav to Blocked Numbers, Repeat-Caller Breakthrough switch `settings_repeat_caller_switch`, Blocking schedule selector `settings_schedule_row`, Caller & Spam ID toggle, Filter suspected spam toggle, conditional role prompts), *Display options* (Theme dialog `System`/`Light`/`Dark`, API 31+ Dynamic Color toggle, Sort by last name), *Sounds & calling* (Dialpad tones, Haptics, Flip-to-Silence toggle `settings_flip_to_silence_switch`, Offline Caller ID Announcer dialog `settings_caller_id_announcer_row` with `Never`/`Headset only`/`Always`, Speed-Dial `2`–`9` manager `settings_speed_dial_row`, Quick responses multiline editor, Voicemail number editor, Calling accounts, System sound settings), *Device & background reliability* (Battery optimization status + OEM intent launcher, API 34+ Full-screen intent status), *About* (`v${BuildConfig.VERSION_NAME}` / build `${BuildConfig.VERSION_CODE}`) |
| Sub-view: `CALL_HISTORY` | `SubDestination.CALL_HISTORY` | Full `RecentsScreen` view with top-bar `"Clear history"` confirmation dialog |
| Call Window (`InCallScreen`) | Active `InCallActivity` | Pure white `#FFFFFF` root surface (`InCallBackgroundTop`, `testTag("incall_screen_root")`) enforcing `SideEffect { hostView.isForceDarkAllowed = false }` (API 29+) and `CompositionLocalProvider(LocalContentColor provides InCallOnBackground)` across incoming, outgoing, active, hold, IVR keypad, and call-ended states; secondary held-call swap pill (`incall_held_banner`); active/incoming SIM badge (`incall_sim_badge`); caller labels (`incall_status_label`, `incall_contact_avatar`, `incall_caller_title`, `incall_caller_subtitle`); one-tap Saved IVR Action Pills row (`incall_ivr_shortcuts_row`, visible when matching shortcuts exist) sending DTMF sequences; Incoming state: `"Message"` quick SMS dialog (`incall_quick_reply_button`) + `IncomingCallSwipeBar` (`incoming_call_swipe_bar`, `incall_swipe_hint`, `thresholdPx = maxTravelPx * 0.75f`, drag right answers, drag left declines, taps/short drags snap back); Active/Dialing/Holding state: compact `Note` scratchpad trigger (`incall_action_note`) + 2-row action grid (`incall_action_mute`, `incall_action_keypad`, `incall_action_audio`, `incall_action_add_call`, `incall_action_hold`, `incall_action_merge` or `incall_action_swap`) + Red End FAB (`incall_end_call_button`); Ended fallback state (`incall_ended_container`, `incall_call_ended_text`); IVR mode: compact header, entered DTMF sequence bar, `Clear`, clipboard `"Paste & send"`, 3x4 DTMF pad (`incall_ivr_keypad`, keys `incall_ivr_key_<digit>`) with sublabels, concurrent `Mute` + `AudioRoute` + `End call` + `"Hide keypad"` (`incall_hide_keypad_button`); Modals: pure white (`Color.White`) `AlertDialog` containers with light option cards (`GoogleSurfaceContainerLowLight` / `GoogleBluePrimaryContainerLight`) for audio output selector, `"Send IVR tones?"` post-dial `;` dialog, quick SMS decline replies, Dual-SIM `"Choose SIM for this call"` dialog with `"Set as default for calls"`, and white-surface `"Call note"` scratchpad dialog (`incall_note_dialog`, `incall_note_input`) |

**In-Call Visual Theme & Palette (`values/themes.xml` & `ui/theme/Color.kt`):**
- **`Theme.Phone` (`parent="android:Theme.Material.Light.NoActionBar"`):** Sets `<item name="android:forceDarkAllowed">false</item>` application-wide.
- **`Theme.Phone.InCall` (`parent="Theme.Phone"`):** Sets `<item name="android:forceDarkAllowed">false</item>` and `<item name="android:windowBackground">@android:color/white</item>` on `InCallActivity`.
- **`InCall*` Color Tokens (`Color.kt`):** `InCallBackgroundTop`, `InCallBackgroundMiddle`, `InCallBackgroundBottom`, and `InCallSwipePuckContainer` (`0xFFFFFFFF`); `InCallOnBackground` (`GoogleOnSurfaceLight` `0xFF1F1F1F`), `InCallOnBackgroundSecondary` (`GoogleOnSurfaceVariantLight` `0xFF444746`), and `InCallStatusAccent` (`GoogleBluePrimaryLight` `0xFF0B57D0`); `InCallBannerContainer` (`0xFFE8EEF7`), `InCallButtonContainer` and `InCallKeypadKeyContainer` (`0xFFE9EEF6`), `InCallButtonActiveContainer` (`GoogleBluePrimaryLight`), `InCallButtonActiveContent` (`0xFFFFFFFF`), `InCallButtonDisabledContainer` (`0xFFF3F6FB`), `InCallButtonDisabledContent` (`0x611F1F1F`), `InCallSwipeTrackContainer` (`0xFFE5EAF2`), `InCallSwipeAnswerTrackTint` (`0xFFC4EED0`), and `InCallSwipeDeclineTrackTint` (`0xFFFFDAD6`).

---

## 7. Core Domain Logic, Algorithms & Workflows

### Phone Number Normalization & Matching (`PhoneNumberNormalizer.kt`)
1. `sanitizeIncomingHandle(raw: String?)`:
   - Trims input; returns `""` on null or blank.
   - Strips scheme prefix case-insensitively (`tel:`, `sips:`, `sip:`, `voicemail:`).
   - Calls `safeDecodePercentTokens`: decodes `%2B` (`+`), `%23` (`#`), `%2A` (`*`), `%20` (space) without throwing on malformed `%` sequences.
   - Drops SIP domain (`@` suffix) and post-dial extensions (`;`, `,`).
   - Removes `INVISIBLE_AND_SEPARATOR_CHARS` (spaces, tabs, newlines, `-`, `(`, `)`, `.`, `/`, NBSP `\u00A0`, BOM `\uFEFF`, `\u061C`, zero-width spaces `\u200B`–`\u200F`, directional embeddings `\u202A`–`\u202E`, directional isolates `\u2066`–`\u2069`).
   - Retains only a leading `+` (index 0) plus `'0'..'9'`, `'*'`, `'#'`.
2. `expandMatchCandidates(raw, defaultCountryIso, patternStartsWithPlus)`:
   - Maps 65 country ISO entries in `COUNTRY_CALLING_CODES` (covering ITU-shared zones such as `+1` across US/CA/PR/DO/JM, `+7` RU, `+44` GB/UK, `+49` DE, `+81` JP, `+91` IN, `+971` AE, `+55` BR, `+27` ZA, and 50+ additional nations).
   - When `patternStartsWithPlus == true`: keeps explicit `+`-prefixed sanitized string intact (preventing cross-country bleed); for numeric strings (`length >= 7`), expands by prepending `+` (if already prefixed with `countryCode` and length `>= codeLen + 7`), replacing leading trunk `'0'` with `+$countryCode`, or prepending `+$countryCode`.
   - When `patternStartsWithPlus == false`: for `+`-prefixed incoming handles, adds digits-without-plus and (when matching `countryCode` and national length `>= 6`) both `national` and `"0$national"`; for local numbers, adds `sanitized`, strips `countryCode` when length `>= codeLen + 7`, or strips leading `'0'` when length `>= 7`.
3. `splitCountryCode(e164Digits)`, `normalizeLookupKey(raw, defaultCountryIso)`, and `numbersMatch(first, second, defaultCountryIso)`:
   - `splitCountryCode` extracts the longest matching ITU calling code + national body from `+`-prefixed digits.
   - `normalizeLookupKey` canonicalizes regional local/trunk-`0` numbers into `+$countryCode$national` keys for SQLite lookup across `IvrShortcutsRepository`, `CallNotesRepository`, and `PreferredSimRepository`, while `numbersMatch` performs cross-variant candidate equality across `+CC`, `0`-trunk, and local forms.
4. `isEmergencyNumber(raw)`: Checks `sanitized` and `sanitized.removePrefix("+")` against `EMERGENCY_NUMBERS` (`911`, `112`, `999`, `000`, `100`, `101`, `102`, `108`, `110`, `118`, `119`, `122`, `9911`).

### Wildcard Pattern Validation, Smart Presets & Linear Matcher (`WildcardPhoneMatcher.kt`, `SmartBlockPresetGenerator.kt`)
1. `validateAndNormalizePattern(rawPattern)`:
   - Rejects blank input (`PatternValidationResult.Invalid`).
   - Permits `(` and `)` as phone formatting punctuation, while rejecting unsupported regex metacharacters `[` `]` `{` `}` `^` `$` `\` `|` before normalization.
   - Strips formatting/bidi characters (`STRIPPABLE_FORMATTING`), requires `+` only at index `0`, collapses consecutive `*` (`***` becomes `*`), accepts `'?'`, `'0'..'9'`, `'#'`, and rejects any other character (e.g., letters).
   - Requires at least one digit, `#`, `*`, or `?` (`""` and `"+"` are rejected).
   - Classifies `RuleKind.WILDCARD` when `'*' in normalized || '?' in normalized`, else `RuleKind.EXACT`.
   - Flags `isBroadPattern = true` with a warning message for `"*"`, `"+*"`, `"?*"`, `"+?*"`, `"??*"`, and `"+??*"`.
2. Linear `O(N * M)` Glob Engine (`matchesLiteralCandidate(normalizedPattern, candidate)`):
   - Uses two-pointer iteration with backtracking anchors (`starIdx`, `matchAfterStar`) rather than JVM backtracking regex execution, guaranteeing linear worst-case runtime (verified `< 20 ms` for 200-char adversarial `*1*1*1*1*1*1*1*1*1*1*2` inputs).
   - `toAnchoredRegexString` escapes `+` and regex metacharacters, converts `*` -> `.*` and `?` -> `.`, wraps with `\A` prefix and `\z` suffix for display preview and regex equivalence testing.
3. Smart Series Presets & Live Impact Preview (`SmartBlockPresetGenerator`):
   - `generatePresets(rawNumber, defaultCountryIso)` builds up to 3 presets validated through `WildcardPhoneMatcher`: (a) `EXACT` (`sanitized`), (b) `LAST_4_WILDCARD` (replacing the final 4 digits with `????` when `body.length >= 5`), and (c) `SERIES_PREFIX` (specializing India `+91`/`0`-trunk/`bare` `140*` and `1600*` telemarketer headers, E.164 `+CC` prefixes, `0`-trunk STD prefixes, or local prefixes with trailing `*`).
   - `evaluateImpact(pattern, callLogs, contacts, defaultCountryIso)` counts matching non-blocked entries in `callLogs` (`matchingCallCount`) and matching saved contacts (`matchingContactCount`, returning up to 5 `matchingContactNames` to warn before saving).

### Call Screening Policy, Schedule Modes & Precedence (`CallBlockingEvaluator.evaluate`)
Evaluated identically in `PhoneCallScreeningService`, `PhoneInCallService.shouldRejectIncomingAtInCallLayer`, and `BlockedNumbersScreen`'s live `"Test a phone number"` card (accepting optional `currentMinuteOfDay: Int?` for deterministic clock injection):
1. Outgoing calls (`!context.isIncoming`) -> **Allowed**.
2. Emergency numbers (`context.isEmergency || PhoneNumberNormalizer.isEmergencyNumber`) -> **Allowed**.
3. Blocking Schedule Window check (`isWithinBlockingSchedule(settings, minuteNow)`):
   - `STRICTLY_ALL` (`"Strictly All"`, default): active 24/7 (`true` for every minute `0..1439`).
   - `NIGHT_HOURS`: `22:00` (`1320`) to `07:00` (`420`), wrapping across midnight.
   - `WORK_HOURS`: `09:00` (`540`) to `18:00` (`1080`).
   - `CUSTOM`: `isMinuteInWindow(minuteOfDay, customScheduleStartMinute, customScheduleEndMinute)` supporting same-day windows (`start < end`), midnight-wrapping windows (`start > end`), and 24/7 (`start == end`).
   - Calls arriving outside the active window -> **Allowed**.
4. Repeat-caller breakthrough flag: `breakthroughAllowed = settings.allowRepeatCallerBreakthrough && context.isRepeatCallerRecent` (`false` by default).
5. Unidentified / restricted handles (`presentation != PRESENTATION_ALLOWED || sanitized.isEmpty()`):
   - **Blocked (`UNKNOWN_OR_PRIVATE`)** when `settings.blockUnknownPrivate == true` and `!breakthroughAllowed`; otherwise **Allowed** (never matched against `*`).
6. Enabled `RuleKind.EXACT` rules -> **Blocked (`EXACT_RULE`)** (applies unconditionally, even to saved contacts and repeat callers).
7. Enabled `RuleKind.WILDCARD` rules (skipped when `(context.isSavedContact && settings.allowContactsBypassPatterns)` or `breakthroughAllowed`) -> **Blocked (`WILDCARD_PATTERN`)**.
8. STIR/SHAKEN network spam flag (`settings.filterSuspectedSpam && verificationStatus == Connection.VERIFICATION_STATUS_FAILED && !breakthroughAllowed`) -> **Blocked (`SUSPECTED_SPAM`)**.
9. Default -> **Allowed**.

### Dual-Layer Enforcement, Audit Deduplication & 3-Minute Repeat-Caller Detection
- `PhoneCallScreeningService.screenCallValues` and `PhoneInCallService.shouldRejectIncomingAtInCallLayer` both invoke `BlockedNumbersRepository.wasRecentlyBlocked(rawNumber, windowMillis = 4_000L)` before calling `recordBlockedCall` + `callLogRepository.refresh()`, ensuring that if both Telecom layers screen the same call within 4 seconds, only one `blocked_call_logs` audit row and one `match_count` increment are recorded.
- `BlockedNumbersRepository.isRecentRepeatCaller(rawNumber, nowMillis, windowMillis = 180_000L)` checks within a rolling 3-minute (`180_000 ms`) window across: (1) `blocked_call_logs` excluding `BlockReason.EXACT_RULE`, (2) `local_call_logs` with `call_type IN ('MISSED', 'REJECTED')`, and (3) system `CallLog.Calls` (`MISSED_TYPE`, `REJECTED_TYPE` when `READ_CALL_LOG` is granted) using `PhoneNumberNormalizer.numbersMatch`.
- `BlockedNumbersRepository.syncExactNumberToSystem` mirrors enabled `RuleKind.EXACT` numbers into Android's `BlockedNumberContract.BlockedNumbers` provider whenever the app holds `ROLE_DIALER` and `canCurrentUserBlockNumbers(context)` is `true` (errors swallowed via `runCatching`).

### Block Rule JSON File Export & Import (`BlockedNumbersRepository`)
- `exportRulesToUri(contentResolver, uri)` handles `file://` URIs directly via `FileOutputStream(file, false)` (truncating overwrites) and SAF `content://` URIs by trying `openOutputStream(uri, "wt")`, then `"w"`, then default mode, encoding UTF-8 `ExportedRulesPayload` via `encodeExportPayload`.
- `importRulesFromStream(inputStream)` buffers up to `MAX_IMPORT_BYTES + 1` bytes in 8 KB chunks (failing cleanly if `> 5 MB`), decodes UTF-8, strips optional BOM `\uFEFF`, rejects blank content or malformed JSON (`SerializationException`), and applies each DTO via `addRule` to return exact `ImportResult(imported, skippedDuplicates, invalid)`.

### T9 Dialpad Search, Call Notes Scratchpad & Call Log Grouping
- **`T9DialerSearchEngine.search(queryDigits, contacts)`:**
  - Strips diacritics via `Normalizer.Form.NFD` + `\p{InCombiningDiacriticalMarks}+`.
  - Maps `a-z` to ITU keypad `'2'..'9'`, `'+'` to `'0'`, keeping digits/`*`/`#`.
  - Computes lowest best score across phone matching (`10` exact, `25` prefix, `50` contains) and name matching (`15` full T9 prefix, `20` any word start prefix, `30` initials prefix, `60` substring), subtracts `5` favorite boost, and sorts by `(score ASC, displayName lowercase ASC)`.
- **`CallNotesRepository.resolveNotesByCallEntry` & `textSearchCallNotes`:**
  - Resolves pinned notes onto `CallLogEntry` objects in 2 passes: Pass 1 binds exact `call_log_id == entry.id` rows; Pass 2 pairs session-created notes 1-to-1 against `entries` matching via `PhoneNumberNormalizer.numbersMatch` within `SESSION_MATCH_WINDOW_MILLIS = 30 * 60 * 1000L` (nearest timestamp delta first). `MainViewModel.textSearchCallNotes` filters notes by note text or number and enriches display names from `contactsFlow`.
- **`CallLogGrouper.group`:** Sorts descending by `timestampMillis`, assigns `TODAY` / `YESTERDAY` / `OLDER`, and merges strictly adjacent entries matching `(dayBucket, normalizedNumber without leading '+', CallDirectionType)`. Note: empty/unknown numbers generate unique keys `"unknown_${entry.id}"` so unidentified calls are never collapsed together.

### Flip-to-Silence, Offline Caller ID Announcer, Offline QR & Audio/SIM Workflows
- **`FlipToSilenceDetector`:** Consumes `Sensor.TYPE_ACCELEROMETER` (`SENSOR_DELAY_UI`) during `STATE_RINGING`; arms only after seeing a face-up/tilted sample (`z > -4.0f`) so phones already lying face-down in pockets do not trigger falsely, then requires `2` consecutive flat face-down samples (`z < -7.5f`, `|x| < 4.5f`, `|y| < 4.5f`) to fire `silenceRinger()` once per ringing call and unregister immediately.
- **`CallerIdAnnouncer`:** Guards announcements via `shouldAnnounce(mode, ringerMode, audioRoute, hasHeadsetConnected)`: stays silent when `mode == NEVER` or `ringerMode != RINGER_MODE_NORMAL`; in `HEADSET_ONLY` requires `BLUETOOTH`/`WIRED_HEADSET` route or a connected wired/Bluetooth/USB/BLE audio output device; configures offline `TextToSpeech` prioritizing `Locale("en", "IN")` -> default locale -> `Locale.US` with `KEY_FEATURE_NETWORK_SYNTHESIS = "false"` wrapped in `runCatching`.
- **`QrCodeGenerator`:** Formats `VCARD 3.0` (`buildVCard30` escaping `\`, newlines, `,`, `;`) and encodes UTF-8 bytes offline into ISO/IEC 18004 QR matrices (`encode`) across ECC Level `M` Versions `1` (`21x21`) through `15` (`77x77`), computing GF(256) polynomial `0x11D` Reed-Solomon parity, block interleaving, finder/timing/alignment/format/version modules, and selecting the minimum penalty across all 8 ISO data masks.
- **`VoicemailAudioPlayer`:** Streams valid `contentUriString` URIs through Android `MediaPlayer` (`USAGE_MEDIA` when Speaker enabled, `USAGE_VOICE_COMMUNICATION` when Earpiece selected) polling progress every `150 ms`; if `contentUriString` is null, blank, or unplayable, cleanly invokes `onFallbackToSimulated` so the coroutine scrubber runs without error.
- **`PreferredSimRepository` & `DialerCallController`:** Persists per-contact preferred SIM `PhoneAccountHandle` identifiers keyed by `normalizeLookupKey`; `DialerCallController.placeCall` attaches `TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE`, and `CallManager` automatically calls `selectPhoneAccount` during `STATE_SELECT_PHONE_ACCOUNT` when a matching preferred handle is present.
- **`DialUriBuilder` & `IncomingCallSwipeBar`:** Intercepts `*#06#` (`isImeiCheckCode`) to display an informational dialog instead of dialing; encodes other USSD/MMI hashes (`*123#`) and IVR pause/wait strings (`+18005551234,1;99#`) via `Uri.fromParts("tel", cleaned, null)`. `IncomingCallSwipeBar` computes `maxTravelPx = ((trackWidthPx - puckSizePx - insetPx * 2f) / 2f).coerceAtLeast(1f)` and `thresholdPx = maxTravelPx * 0.75f` so single clicks, vertical swipes, and short horizontal pocket brushes (`abs(finalOffset) < thresholdPx`) animate smoothly back to `0f` (`tween(180ms)`).

---

## 8. Authentication, Authorization & Security Controls

### Application Authentication
- **Not Applicable:** No user login, OAuth/OIDC, JWT, or remote session mechanism exists; the app runs locally as a system-privileged Default Phone App replacement.

### Android Permission, Role & Service Protection Matrix

| Permission / Role / Control | Classification | Enforcement Site & Behavior |
| :--- | :--- | :--- |
| `RoleManager.ROLE_DIALER` | Privileged OS Role | Checked via `DefaultDialerHelper.isDefaultDialer`; auto-prompted on launch in `MainActivity`; required by OS to bind `PhoneInCallService`, show in-call UI, silence ringer, and write `BlockedNumberContract` |
| `RoleManager.ROLE_CALL_SCREENING` | Privileged OS Role | Requested interactively from Settings / Blocked Numbers chip; allows background pre-ring rejection via `PhoneCallScreeningService` |
| `BIND_INCALL_SERVICE` / `BIND_SCREENING_SERVICE` | System Signature Service Permissions | Enforced on `PhoneInCallService` and `PhoneCallScreeningService` in `AndroidManifest.xml` so only Android Telecom can bind to them |
| `exported="false"` | Component Isolation | Restricts `InCallActivity` and `CallNotificationActionReceiver` from external third-party launches |
| `CALL_PHONE`, `READ_PHONE_STATE`, `READ_PHONE_NUMBERS`, `ANSWER_PHONE_CALLS` | Runtime Danger Permissions | Requested after dialer role prompt via `ActivityResultContracts.RequestMultiplePermissions` (`MainActivity`); used for `TelecomManager.placeCall` and call state |
| `READ_CALL_LOG`, `WRITE_CALL_LOG`, `READ_CONTACTS`, `WRITE_CONTACTS` | Runtime Permissions with Fallback | Guarded before every `ContentResolver` query/write; denied permissions gracefully fall back to SQLite `local_contacts` & `local_call_logs` |
| `BLUETOOTH_CONNECT` | Runtime Permission (`SDK >= 31`) | Included in `DefaultDialerHelper.requiredRuntimePermissions` for Android 12+ Bluetooth audio routing |
| `POST_NOTIFICATIONS` | Runtime Permission (`SDK >= 33`) | Requested on Android 13+ for incoming/ongoing `CallStyle` notifications |
| `USE_FULL_SCREEN_INTENT` | Normal / Special App Access (`SDK >= 34`) | Monitored via `NotificationManager.canUseFullScreenIntent()`; deep-links to `ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT` in Settings |
| `MANAGE_OWN_CALLS`, `READ_VOICEMAIL`, `WRITE_VOICEMAIL`, `ADD_VOICEMAIL`, `MODIFY_AUDIO_SETTINGS`, `VIBRATE`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_PHONE_CALL` | Normal / Signature Telecom & Service Permissions | Declared in `AndroidManifest.xml` for Telecom integration, DTMF tones, proximity wake lock, and Android 14+ foreground phone service |

### Input Sanitization, Data Protection & Build Security
- **SQL Injection Defense:** Every `SQLiteDatabase` insert/update/delete/rawQuery in `BlockedNumbersRepository`, `ContactsRepository`, `CallLogRepository`, and `VoicemailRepository` uses `?` bind-parameter placeholders (`whereArgs` / `ContentValues`); zero raw string concatenation of user input into SQL statements.
- **Regex / ReDoS Defense:** `WildcardPhoneMatcher.validateAndNormalizePattern` rejects arbitrary regex syntax (`[`, `]`, `{`, `}`, `^`, `$`, `\`, `|`) and incoming matching executes in bounded `O(N * M)` two-pointer time rather than backtracking regex evaluation.
- **Unicode & Handle Spoofing Defense:** `PhoneNumberNormalizer.sanitizeIncomingHandle` strips Unicode bidi overrides, zero-width characters, and URI wrappers before matching or storing normalized numbers.
- **OOM & File Parsing Guard:** `BlockedNumbersRepository.importRulesFromStream` enforces a hard `MAX_IMPORT_BYTES = 5 * 1024 * 1024` (5 MB) stream cap before JSON decoding.
- **Critical Call Safety Invariants:** Outgoing calls and 13 emergency numbers (`911`, `112`, `999`, `000`, `100`, `101`, `102`, `108`, `110`, `118`, `119`, `122`, `9911`) are unconditionally allowed, and restricted/empty handles never match `*` wildcard rules unless `blockUnknownPrivate` is explicitly enabled.
- **Release Signing Integrity:** Signed with v1 (JAR), v2, and v3 APK Signature Schemes (`keystore/myphone-private.jks` excluded by `.gitignore` and never committed to source control).

---

## 9. External Integrations & Third-Party Services

### Network & Third-Party Cloud Isolation
- **Strict Offline Isolation:** The application declares zero network permissions (`INTERNET` is absent) and embeds zero third-party cloud, crash reporting, ads, or analytics SDKs. All processing, storage, and UI rendering happen strictly on-device.

### Android OS Framework & System Provider Integrations

| OS Subsystem / Contract | APIs Used | Timeout / Fallback / Cross-OEM Behavior |
| :--- | :--- | :--- |
| **Android Telecom (`TelecomManager`, `InCallService`, `CallScreeningService`)** | `placeCall`, `getDefaultDialerPackage`, `callCapablePhoneAccounts`, `getPhoneAccount`, `silenceRinger`, `Call.answer`, `Call.reject`, `Call.hold`, `Call.unhold`, `Call.conference`, `Call.mergeConference`, `Call.postDialContinue`, `Call.playDtmfTone`/`stopDtmfTone`, `Call.phoneAccountSelected` | Falls back from `TelecomManager.placeCall` to `Intent(Intent.ACTION_DIAL)` if `CALL_PHONE` permission or Telecom placement fails; falls back on API `< 30` from `Call.reject(Int)` to `reject(Boolean, String?)` |
| **Android 14+ Audio Endpoint Routing (`Api34CallEndpointHelper`)** | `CallEndpoint`, `InCallService.requestCallEndpointChange`, `CallAudioState` (`ROUTE_EARPIECE`, `ROUTE_SPEAKER`, `ROUTE_BLUETOOTH`, `ROUTE_WIRED_HEADSET`) | Isolated behind `@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)` so Android 10–13 Dalvik/ART verification never resolves API 34 classes; falls back cleanly to `setAudioRoute(legacyRoute)` if `availableEndpoints` is empty |
| **Role Manager (`RoleManager`)** | `ROLE_DIALER`, `ROLE_CALL_SCREENING`, `createRequestRoleIntent` | Falls back to `TelecomManager.ACTION_CHANGE_DEFAULT_DIALER` when `ROLE_DIALER` is unavailable on older OEM skins |
| **OS Blocked Numbers (`BlockedNumberContract`)** | `BlockedNumbers.CONTENT_URI`, `BlockedNumberContract.unblock`, `canCurrentUserBlockNumbers` | Guarded by `DefaultDialerHelper.isDefaultDialer` and `canCurrentUserBlockNumbers` inside `runCatching`; wildcard rules remain enforced internally even when system table sync isn't permitted |
| **Contacts Provider (`ContactsContract`)** | `Contacts.CONTENT_URI`, `CommonDataKinds.Phone.CONTENT_URI`, `PhoneLookup.CONTENT_FILTER_URI`, `RawContacts`, `Data`, `applyBatch`, `ContentObserver` | Guarded by `READ_CONTACTS` / `WRITE_CONTACTS`; seamlessly reads and writes local SQLite `local_contacts` when permissions are denied |
| **Call Log & Voicemail Providers (`CallLog.Calls`, `VoicemailContract`)** | `CallLog.Calls.CONTENT_URI`, `CallLog.Calls.PHONE_ACCOUNT_ID`, `CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME`, `VoicemailContract.Voicemails.CONTENT_URI`, `VoicemailContract.Voicemails.HAS_CONTENT`, `ContentObserver` | Capped queries (`300` system call logs), unified with local SQLite tables, 3s deduplication window between system `BLOCKED_TYPE` and `blocked_call_logs`, cached per-account SIM label lookup via `TelecomManager.getPhoneAccount`, and `contentUriString` attachment when `HAS_CONTENT != 0` |
| **Storage Access Framework (`ActivityResultContracts`)** | `CreateDocument("application/json")`, `OpenDocument()`, `ContentResolver.openInputStream`/`openOutputStream` | Launches OpenDocument with `["application/json", "text/plain", "application/octet-stream", "*/*"]` for OEM file manager compatibility; shows snackbar on `ActivityNotFoundException` or IO errors |
| **Telephony, Audio, Haptics & WakeLock** | `TelephonyManager` (`networkCountryIso`/`simCountryIso`), `ToneGenerator(STREAM_DTMF)`, `PowerManager` (`PROXIMITY_SCREEN_OFF_WAKE_LOCK`), `MediaPlayer`, `AudioAttributes`, `AudioManager`/`RingtoneManager` | `PROXIMITY_SCREEN_OFF_WAKE_LOCK` guarded by `isWakeLockLevelSupported` and acquired with 4-hour max timeout; `ToneGenerator` creation/release wrapped in `runCatching`; `VoicemailAudioPlayer` routes `MediaPlayer` between `USAGE_MEDIA` (speaker) and `USAGE_VOICE_COMMUNICATION` (earpiece) inside `runCatching` and falls back to the simulated `150 ms` scrubber if playback preparation fails |
| **Motion Sensors (`FlipToSilenceDetector`)** | `SensorManager`, `Sensor.TYPE_ACCELEROMETER`, `SensorEventListener` | Zero additional manifest permissions; registers at `SENSOR_DELAY_UI` only during `Call.STATE_RINGING` when `flipToSilenceEnabled` is `true`, invokes `TelecomManager.silenceRinger()` at most once per ringing cycle, and unregisters immediately on silence, answer, call end, or service destroy |
| **Offline Text-to-Speech (`CallerIdAnnouncer`)** | `android.speech.tts.TextToSpeech`, `AudioManager`, `AudioDeviceInfo` | Forces offline synthesis via `Engine.KEY_FEATURE_NETWORK_SYNTHESIS = "false"` with `Locale("en", "IN")` -> `Locale.getDefault()` -> `Locale.US` fallback, checks `RINGER_MODE_NORMAL` and wired/BT/USB headset routes for `HEADSET_ONLY`, exposes `TtsBackend` injection for unit testing, and wraps engine calls in `runCatching` |
| **OEM Settings Fallback Chains (`DefaultDialerHelper`)** | Calling accounts, Battery optimization (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`), Full-screen intent (`ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT`), Notification & Sound settings | `launchFirstResolvable` tries specific settings actions down to `ACTION_APPLICATION_DETAILS_SETTINGS` and `ACTION_SETTINGS` so non-Pixel OEM skins never crash on missing vendor activities |

---

## 10. Configuration, Environment Variables & Feature Flags

All environment variables, build properties, version metadata keys, and runtime settings keys present in the repository are listed below:

| Name / Key | Source File | Type | Required | Default Value | Exact Effect |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `VERSION_NAME` | `version.properties` | `String` (SemVer) | Yes | `"1.5.0"` | Sets `android.defaultConfig.versionName`, `BuildConfig.VERSION_NAME`, APK output filename `dist/MyPhone-v<VERSION_NAME>.apk`, and UI/Settings version labels |
| `VERSION_CODE` | `version.properties` | `Int` | Yes | `9` | Sets `android.defaultConfig.versionCode` and `BuildConfig.VERSION_CODE`; validated by `publish-release.sh` via `aapt2 dump badging` |
| `versionName` (Gradle property) | `app/build.gradle.kts` | `String` | No | Value from `version.properties` (`"1.0.0"` if missing) | Overrides `VERSION_NAME` when passed via `-PversionName=<value>` |
| `versionCode` (Gradle property) | `app/build.gradle.kts` | `Int` | No | Value from `version.properties` (`1` if missing) | Overrides `VERSION_CODE` when passed via `-PversionCode=<value>` |
| `MYPHONE_KEYSTORE_PASS` | `app/build.gradle.kts`, `scripts/publish-release.sh` | `String` (Env) | No | `<REDACTED_LOCAL_DEFAULT>` | Overrides keystore password used by Gradle `releasePrivate` signing config and `apksigner` |
| `MYPHONE_KEY_PASS` | `app/build.gradle.kts`, `scripts/publish-release.sh` | `String` (Env) | No | `<REDACTED_LOCAL_DEFAULT>` | Overrides private key alias password during release APK signing |
| `MYPHONE_KEYSTORE` | `scripts/publish-release.sh` | `Path` (Env) | No | `"keystore/myphone-private.jks"` | Path to JKS keystore used to sign aligned release APK |
| `MYPHONE_KEY_ALIAS` | `scripts/publish-release.sh` | `String` (Env) | No | `"myphone"` | Key alias inside keystore for `apksigner` |
| `ANDROID_HOME` | `scripts/publish-release.sh` | `Path` (Env) | No | `$HOME/Android/Sdk` fallback | Locates latest Android SDK `build-tools` (`zipalign`, `apksigner`, `aapt2`) |
| `ANDROID_SDK_ROOT` | `scripts/publish-release.sh` | `Path` (Env) | No | `$HOME/Android/Sdk` fallback | Secondary fallback if `ANDROID_HOME` is unset |
| `sdk.dir` | `local.properties` (git-ignored) | `Path` | Yes (local build) | Machine-local SDK path | Instructs AGP where Android SDK platforms/build-tools live |
| `org.gradle.jvmargs` | `gradle.properties` | `String` | No | `"-Xmx2048m -Dfile.encoding=UTF-8"` | Sets Gradle daemon JVM heap and UTF-8 encoding |
| `org.gradle.caching` | `gradle.properties` | `Boolean` | No | `true` | Enables Gradle local build cache |
| `org.gradle.configuration-cache` | `gradle.properties` | `Boolean` | No | `true` | Enables Gradle configuration cache |
| `android.useAndroidX` | `gradle.properties` | `Boolean` | Yes | `true` | Enables AndroidX namespace libraries |
| `kotlin.code.style` | `gradle.properties` | `String` | No | `"official"` | Sets Kotlin formatter convention |
| `android.nonTransitiveRClass` | `gradle.properties` | `Boolean` | No | `true` | Scopes generated `R` classes strictly to module resources |
| `DISTRIBUTION_URL` / `distributionSha256Sum` | `gradle/wrapper/gradle-wrapper.properties` | URL / Hex | Yes | Gradle `9.1.0` + pinned SHA-256 | Pins and validates Gradle wrapper binary integrity |
| `block_unknown_private` | `SettingsRepository` (`DataStore`) | `Boolean` | No | `false` | Runtime toggle to block restricted/private/empty caller IDs |
| `allow_contacts_bypass_patterns` | `SettingsRepository` (`DataStore`) | `Boolean` | No | `true` | Runtime toggle letting saved contacts bypass `*` / `?` wildcard rules |
| `filter_suspected_spam` | `SettingsRepository` (`DataStore`) | `Boolean` | No | `false` | Runtime toggle rejecting `VERIFICATION_STATUS_FAILED` callers |
| `show_caller_and_spam_id` | `SettingsRepository` (`DataStore`) | `Boolean` | No | `true` | Stored Caller ID display preference toggle in Settings |
| `theme_mode` | `SettingsRepository` (`DataStore`) | `String` | No | `"SYSTEM"` | Runtime theme mode (`SYSTEM`, `LIGHT`, `DARK`) applied to `MainActivity` (`InCallActivity` pins `ThemeMode.LIGHT`) |
| `dynamic_color_enabled` | `SettingsRepository` (`DataStore`) | `Boolean` | No | `true` | Enables Android 12+ Material You dynamic wallpaper color palette in `MainActivity` (`InCallActivity` pins `dynamicColor = false`) |
| `contact_sort_order` | `SettingsRepository` (`DataStore`) | `String` | No | `"FIRST_NAME"` | Sorts Contacts tab by `FIRST_NAME` or `LAST_NAME` |
| `name_display_format` | `SettingsRepository` (`DataStore`) | `String` | No | `"FIRST_LAST"` | Persisted preference (`FIRST_LAST` / `LAST_FIRST`) exposed on `SettingsRepository` |
| `dialpad_tones_enabled` | `SettingsRepository` (`DataStore`) | `Boolean` | No | `true` | Enables/disables audible `ToneGenerator` feedback in `DialpadSheet` |
| `vibrate_on_call_actions` | `SettingsRepository` (`DataStore`) | `Boolean` | No | `true` | Enables/disables `KEYBOARD_TAP` haptic feedback in `DialpadSheet` |
| `voicemail_number` | `SettingsRepository` (`DataStore`) | `String` | No | `"*86"` | Voicemail speed-dial destination (`1` long-press & Voicemail tab Dial button) |
| `quick_responses_json` | `SettingsRepository` (`DataStore`) | `String` (JSON) | No | 4 default SMS decline strings | Editable SMS quick-decline replies shown during incoming calls |
| `default_country_iso_override` | `SettingsRepository` (`DataStore`) | `String` | No | `""` | Explicit 2-letter ISO country override prioritized ahead of `TelephonyManager` & `Locale` |
| `allow_repeat_caller_breakthrough` | `SettingsRepository` (`DataStore`) | `Boolean` | No | `false` | Optional toggle allowing a repeat call from the same normalized handle within `180_000 ms` (`3` min) to ring through when previously blocked or missed |
| `blocking_schedule_mode` | `SettingsRepository` (`DataStore`) | `BlockingScheduleMode` (`String`) | No | `"STRICTLY_ALL"` | Active blocking enforcement window (`STRICTLY_ALL`, `NIGHT_HOURS`, `WORK_HOURS`, `CUSTOM`) |
| `custom_schedule_start_minute` | `SettingsRepository` (`DataStore`) | `Int` | No | `1320` (`22 * 60`) | Start minute-of-day (`0..1439`) when `blocking_schedule_mode` is `CUSTOM` |
| `custom_schedule_end_minute` | `SettingsRepository` (`DataStore`) | `Int` | No | `420` (`7 * 60`) | End minute-of-day (`0..1439`) when `blocking_schedule_mode` is `CUSTOM` |
| `flip_to_silence_enabled` | `SettingsRepository` (`DataStore`) | `Boolean` | No | `true` | Enables accelerometer flip-down ringtone silencing during `Call.STATE_RINGING` |
| `caller_id_announcer_mode` | `SettingsRepository` (`DataStore`) | `CallerIdAnnouncerMode` (`String`) | No | `"NEVER"` | Controls offline spoken Caller ID announcements (`NEVER`, `HEADSET_ONLY`, `ALWAYS`) |

---

## 11. Error Handling, Resilience & Observability

### Domain & UI Error Contracts
- **Structured Validation & Mutation Results:**
  - `WildcardPhoneMatcher.validateAndNormalizePattern`: returns `PatternValidationResult.Valid` or `PatternValidationResult.Invalid(errorMessage)` — never throws on malformed patterns.
  - `BlockedNumbersRepository.addRule` & `updateRule`: return sealed `AddRuleResult` (`Success(rule, warningMessage)`, `ValidationError(message)`, `Duplicate(existingRule)`), surfaced directly inside `AddOrEditBlockRuleDialog` and snackbars.
  - `BlockedNumbersRepository.exportRulesToUri` / `importRulesFromUri` / `importRulesFromFile` / `importRulesFromStream`: return Kotlin `Result<Int>` or `Result<ImportResult>` with actionable user-facing messages (`"Selected file is empty"`, `"Selected file is too large (max 5 MB)"`, `"Invalid rules file format (expected JSON)"`, `"Rules file not found"`, `"Unable to open selected file for reading"`, `"Unable to open destination file for writing"`), surfaced via Material 3 `SnackbarHost`.
- **SAF Launcher Resilience:** Launching `CreateDocument` or `OpenDocument` in `BlockedNumbersScreen` is wrapped in `runCatching` and displays `"No file manager app available on this device"` if the OEM image lacks a `DocumentsUI` handler; cancelling the picker (`uri == null`) exits silently without mutating state.
- **OS Provider & Framework Fallbacks:**
  - Permissionless local fallback: `ContactsRepository`, `CallLogRepository`, and `VoicemailRepository` merge OS `ContentResolver` data (only queried when runtime permissions are held) with private SQLite tables so all UI flows function even when permissions are withheld or running under test harnesses.
  - All `ContentResolver`, `RoleManager`, `TelecomManager`, `ToneGenerator`, `NotificationManager`, and `startForeground` / `startActivity` OS integration calls are wrapped in `runCatching` to protect against OEM vendor bugs (`SecurityException`, `ActivityNotFoundException`, foreground start restrictions).
- **Logging, Metrics & Tracing:**
  - No structured telemetry, metrics exporter, distributed tracing, crash reporting SDK, or custom `Log.*` pipeline exists in source code; failures degrade gracefully via `Result`, `getOrNull`/`getOrDefault`, Toast, or Snackbar feedback (`publish-release.sh` logs build verification steps to stdout/stderr).

---

## 12. Build, Tooling, Testing & CI/CD Pipeline

### Build & Packaging Architecture
- **Build System:** Gradle `9.1.0` with AGP `9.0.1` (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 29`).
- **Release Optimization & Signing (`app/build.gradle.kts`):**
  - `isMinifyEnabled = true`, `isShrinkResources = true` (R8 code & resource shrinking).
  - `proguard-rules.pro` keeps `com.myphone.dialer.**` members, generic signatures/annotations, and `kotlinx.serialization` companion/serializer methods so `ExportedRulesPayload` and `ExportedRuleDto` deserialize reliably in R8-shrunk release APKs.
  - `releasePrivate` signing config enables v1, v2, and v3 signatures using `keystore/myphone-private.jks` when present.
- **Alignment & Verification (`scripts/publish-release.sh`):**
  1. `./gradlew testDebugUnitTest assembleRelease`
  2. `zipalign -f -P 16 4` (enforces 16 KB uncompressed shared-object page alignment required by Android 15+ devices)
  3. `apksigner sign --min-sdk-version 24 --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true`
  4. `aapt2 dump badging` (asserts embedded `versionCode` and `versionName` match `version.properties`)
  5. `apksigner verify --min-sdk-version 21 --verbose` & `zipalign -c -P 16 4`
  6. Outputs `dist/MyPhone-v<VERSION_NAME>.apk` and `MyPhone-installable.apk` (both excluded from git via `.gitignore`).

### CI/CD & Workspace Release Automation
- **Remote CI Workflows (`.github/workflows`):** None present in repository (`0` GitHub Actions workflows).
- **Workspace Automation Rule (`AGENTS.md`):** Instructs the coding agent on every code/UI/resource/build edit in `/home/dastoor/Projects/MyPhone` to increment `VERSION_CODE` and bump `VERSION_NAME` in `version.properties`, sync `README.md`, execute `./scripts/publish-release.sh`, verify `git status --short` excludes secrets/APKs/`dist/`, commit and push to `origin/main`, push annotated tag `v<VERSION_NAME>`, run `gh release create v<VERSION_NAME> dist/MyPhone-v<VERSION_NAME>.apk --repo ddastoor/MyPhone`, and verify assets via `gh release view` (explicitly bypassed during `/update-spec` documentation syncs).

### Automated Test Suite Inventory (119 Tests Total)
Executed via `./gradlew testDebugUnitTest` (uses Robolectric `4.16.1` at `@Config(sdk = [34])`, `isIncludeAndroidResources = true`, `isReturnDefaultValues = true`, `maxHeapSize = "2048m"`):

| Test Suite File | Test Runner / Viewport | Count | Verified Behaviors & Edge Cases |
| :--- | :--- | :--- | :--- |
| `domain/blocking/WildcardPhoneMatcherTest.kt` | JUnit4 (pure JVM) | `21` | Exact anchoring, leading/trailing/middle/multiple `*`, `*` collapse, exact-count `?`, `+9198????????`, 4-digit `????` vs `+123`, literal `+` regex escaping, invalid char/regex rejection, broad-pattern warnings, `tel:`/`sip:`/percent-encoding/bidi mark/post-dial sanitization, 65-country code expansion without cross-country bleed, `O(N*M)` `<20ms` ReDoS check, glob vs anchored regex equivalence, null/empty/whitespace never match `*`, 15-digit E.164 max boundary |
| `domain/blocking/CallBlockingEvaluatorTest.kt` | JUnit4 (pure JVM) | `6` | Emergency numbers allowed under `*`/`911`/`112`/failed verification, outgoing never blocked, unknown/private toggle behavior, disabled rules ignored, saved-contact wildcard bypass vs exact-block override, STIR/SHAKEN spam rejection |
| `domain/blocking/SmartBlockPresetGeneratorTest.kt` | JUnit4 (pure JVM) | `4` | Exact, last-4 `????`, and series `*` presets for India `+91`, `0`-trunk STD, `140*`/`1600*` telemarketer headers, and international E.164 numbers, plus saved-contact & call-log impact counts |
| `domain/blocking/BlockingScheduleAndRepeatCallerTest.kt` | JUnit4 (pure JVM) | `4` | `STRICTLY_ALL`, `NIGHT_HOURS`, `WORK_HOURS`, midnight-wrapping `CUSTOM` schedule evaluation, and `allowRepeatCallerBreakthrough` `180_000 ms` repeat-caller override semantics |
| `domain/calllog/CallLogGrouperTest.kt` | JUnit4 (pure JVM) | `2` | Consecutive same-number/type/day merging, `TODAY`/`YESTERDAY`/`OLDER` bucketing, `RecentsFilter` filtering |
| `domain/qr/QrCodeGeneratorTest.kt` | JUnit4 (pure JVM) | `2` | Offline ISO/IEC 18004 ECC-M Versions `1..15` finder/timing pattern matrix validity and `vCard 3.0` (`BEGIN:VCARD`, `VERSION:3.0`, escaping) payload formatting |
| `domain/search/T9DialerSearchEngineTest.kt` | JUnit4 (pure JVM) | `3` | Full T9 name/word-start/diacritic NFD search (`José` -> `5673`), phone exact vs substring ranking, plain-text search |
| `telecom/DefaultDialerAndCompatibilityTest.kt` | Robolectric SDK 34 | `14` | `DialUriBuilder` USSD `#` percent-encoding and IVR `,`/`;` preservation, `RoleManager.ROLE_DIALER` chooser launch & held detection, API 29 vs API 33+ runtime permission sets, `ACTION_DIAL` constant check, OEM settings fallback intent chains, `PowerManager` battery exemption, `BuildConfig` vs `version.properties` sync check, `CallManager.sanitizeDtmfSequence`, `IN_CALL_SERVICE_RINGING=false` manifest check, `CallNotificationManager` legacy channel purge & silent `CallStyle` channels, single `InCallActivity` launch deduplication, installed app & `MAIN`/`LAUNCHER` `MainActivity` icon labels resolving to `"MyPhone"` |
| `data/BlockedNumbersRepositoryTest.kt` | Robolectric SDK 34 | `8` | Rule CRUD/deduplication/toggling, blocked call logging + match-count increment + 4s window check, JSON string round-trip, DataStore settings persistence, file export/import preserving enabled & labels, `Uri.fromFile` + `ShadowContentResolver` `content://` streams, overwrite truncation over 4 KB padding, UTF-8 BOM + empty + corrupt + missing + `>5 MB` stream + mixed valid/duplicate/invalid JSON |
| `data/FeatureRepositoriesUpgradeTest.kt` | Robolectric SDK 34 | `6` | Non-destructive v1-to-v2 `AppDatabaseHelper` upgrade preserving existing tables/rows, `IvrShortcutsRepository`, `CallNotesRepository`, `SpeedDialRepository` (`2..9`), `PreferredSimRepository`, `BlockedNumbersRepository.isRecentRepeatCaller`, and `SettingsRepository` v1.5.0 defaults & persistence |
| `data/ContactsAndCallLogRepositoryTest.kt` | Robolectric SDK 34 | `2` | Local SQLite contact save/lookup/favorite/edit/delete & normalized `(415) 555-0101` lookup, local call logging merged with blocked call log entries |
| `telecom/CallBlockingServiceIntegrationTest.kt` | Robolectric SDK 34 | `2` | `PhoneCallScreeningService.screenCallValues` rejecting matching `*`/`?` rules, allowing valid callers & emergency `911` even with `*` rule, updating `matchCount` and `CallLogRepository` |
| `telecom/FlipToSilenceAndCallerIdAnnouncerTest.kt` | Robolectric SDK 34 | `6` | `FlipToSilenceDetector` face-up -> 2-sample face-down detection, one-shot trigger gating & stop cleanup, and `CallerIdAnnouncer` `NEVER`/`HEADSET_ONLY`/`ALWAYS` ringer/route gating + announcement text formatting + shutdown cleanup |
| `MainActivityDefaultDialerLaunchTest.kt` | Robolectric SDK 34 (`411x914`) | `3` | Launches `ROLE_DIALER` chooser when not default, suppresses role chooser when already default, `ACTION_DIAL` `tel:` URI opens formatted dialpad |
| `ui/ComposeUiScreensTest.kt` | Robolectric SDK 34 (`411x914` Pixel) | `13` | `BlockedNumbersScreen` wildcard rules + live tester, end-to-end SAF `CreateDocument`/`OpenDocument` export/import + picker cancel + corrupt file snackbar using `LocalActivityResultRegistryOwner`, `MainPhoneScreen` tabs/version badge/banner, `DialpadSheet` digits & Call trigger, `InCallScreen` swipe bar rejecting taps/short drags/vertical rubs, left-to-right answer + right-to-left decline gestures, quick SMS decline dialog, WCAG AA `>= 4.5:1` contrast tokens, pure white `#FFFFFF` surface & dark ink across incoming/outgoing/active/hold/IVR/ended states in dark theme, white-container light dialogs, and `InCallActivity` night-mode `Theme.Phone.InCall` + `forceDarkAllowed = false` + white window + light system bars |
| `ui/InCallScreenPixelRenderTest.kt` | Robolectric SDK 34 (`411x914` Pixel, Native Graphics) | `4` | Native `Bitmap`/`Canvas` pixel rendering assertions verifying exact `#FFFFFF` pixels (never `#000000`, `#131314`, `#101926`, or `#0E1A2B`) and `isForceDarkAllowed == false` across incoming (`STATE_RINGING`/`STATE_SIMULATED_RINGING`), outgoing (`STATE_DIALING`/`STATE_CONNECTING`/`STATE_SELECT_PHONE_ACCOUNT` + Dual-SIM), active, IVR keypad, holding, ended, and `-night` `InCallActivity` window interiors |
| `ui/NewFeaturesUiTest.kt` | Robolectric SDK 34 (`411x914` Pixel) | `9` | `SmartSeriesBlockerDialog` presets & impact warning, schedule selector (`STRICTLY_ALL`) & repeat-caller breakthrough toggle in `SettingsScreen`/`BlockedNumbersScreen`, `InCallScreen` white-surface IVR pills & Quick Note dialog, `RecentsScreen` note preview + SIM badge & `MainPhoneScreen` note search, `ContactDetailSheet` IVR/QR/Preferred-SIM controls, `DialpadSheet` `2..9` speed dial, and `VoicemailScreen` speaker/earpiece fallback |
| `ui/NonPixelCompatibilityUiTest.kt` | Robolectric SDK 34 (`360x640` compact) | `10` | Compact 16:9 `DialpadSheet` & `MainPhoneScreen` rendering, Dual-SIM account picker + selection callback, IVR keypad layout & ordered DTMF emission, `;` post-dial `"Send IVR tones?"` confirmation dialog, 2-tap redial populating last outgoing number, swipe-to-answer on `360x640`, and compact `360x640` dark-theme pure white `#FFFFFF` background + `isForceDarkAllowed == false` + dark ink checks for outgoing, Dual-SIM, and incoming calls |

All `119` unit and Robolectric tests (`21 + 6 + 4 + 4 + 2 + 2 + 3 + 14 + 8 + 6 + 2 + 2 + 6 + 3 + 13 + 4 + 9 + 10`) execute locally on JVM without requiring an Android emulator; `app/src/androidTest` does not exist (`0` instrumented tests).

---

## 13. Known Constraints, Quirk Behaviors & Technical Debt

- **Declared But Unused Dependencies:** `app/build.gradle.kts` and `gradle/libs.versions.toml` declare `androidx-navigation3-runtime`, `androidx-navigation3-ui`, `androidx-lifecycle-viewmodel-navigation3`, and `androidx-test-espresso-core`, none of which are imported in `app/src/main` (`MainPhoneScreen` navigates via `PhoneTab` / `SubDestination` state enums) or `app/src/test`.
- **Unreferenced XML Backup Templates:** `AndroidManifest.xml` does not specify `android:fullBackupContent` or `android:dataExtractionRules`, leaving `app/src/main/res/xml/backup_rules.xml` and `app/src/main/res/xml/data_extraction_rules.xml` unreferenced Android Studio starter templates. Line 8 of `app/src/main/res/xml/data_extraction_rules.xml` contains the sole template task-comment marker in the repository.
- **Unwired / Fallback Behaviors:**
  - `VoicemailScreen` streams real `MediaPlayer` audio with `AudioManager` speaker/earpiece routing via `VoicemailAudioPlayer` whenever `VoicemailItem.contentUriString` is non-blank and playable, falling back to the `150 ms` simulated progress scrubber (`progress += 0.05f`) when no playable `VoicemailContract` URI is present (local SQLite voicemails or carriers without visual voicemail audio).
  - `SettingsRepository` persists `name_display_format` (`KEY_NAME_FORMAT`), `show_caller_and_spam_id` (`KEY_CALLER_ID_SPAM`), and `default_country_iso_override` (`KEY_COUNTRY_ISO_OVERRIDE`), of which `name_display_format` has no UI setting row or formatter consumer yet, and `showCallerAndSpamId` has a UI toggle without gating `ContactsRepository` lookup in `CallManager`.
  - `CallNotificationManager.CHANNEL_MISSED` is created in `ensureChannels`, while missed-call notification posting is left to system Telecom/CallLog instead of custom notification posts.
- **Hardcoded Operational Bounds & Environment Quirks:**
  - **Multi-Layer Force-Dark Opt-Out & Pure-White Call Surface Pinning:** Because OEM Android 10+ devices running system dark mode apply GPU RenderThread Force-Dark auto-inversion to light themes, `Theme.Phone`, `Theme.Phone.InCall`, `InCallActivity.window.decorView`, and `InCallScreen`'s `LocalView.current` explicitly disable `forceDarkAllowed`, and `InCallActivity` intentionally bypasses `theme_mode` / `dynamic_color_enabled` preferences in favor of `ThemeMode.LIGHT` (`dynamicColor = false`) to preserve a pure `#FFFFFF` surface across all call states.
  - **Dialog Width Wrapping (`DialogProperties(usePlatformDefaultWidth = false)`):** Custom Compose dialogs in `InCallScreen`, `SettingsScreen`, `BlockedNumbersScreen`, `SmartSeriesBlockerDialog`, `ContactsScreen`, `RecentsScreen`, and `DialpadSheet` opt out of platform default width constraints so dialog cards control their own padding cleanly across compact `360x640` and standard screens.
  - `BlockedNumbersRepository` caps blocked audit log queries at `500` rows (`LIMIT 500`), uses a `4,000 ms` (`wasRecentlyBlocked`) deduplication window, and caps JSON imports at `5 MB` (`MAX_IMPORT_BYTES = 5 * 1024 * 1024`).
  - `CallBlockingEvaluator` fixes the repeat-caller breakthrough lookback window at `REPEAT_CALLER_WINDOW_MILLIS = 180_000L` (`3` minutes).
  - `CallNotesRepository` uses a `SESSION_MATCH_WINDOW_MILLIS = 30 * 60 * 1000L` (`30`-minute) proximity window when associating standalone in-call notes with system/local call log entries.
  - `QrCodeGenerator` supports ISO/IEC 18004 Byte-mode QR encoding at Error Correction Level `M` up to Version `15` (`LEVEL_M_SPECS`).
  - `FlipToSilenceDetector` requires an initial face-up/tilted orientation (`FACE_UP_OR_TILTED_Z_MIN = -4.0f`) followed by `REQUIRED_CONSECUTIVE_SAMPLES = 2` samples with `z < -7.5f` (`FACE_DOWN_Z_MAX`) and `|x|, |y| < 4.5f` (`FACE_DOWN_XY_MAX`).
  - `CallLogRepository` caps system call log reads at `300` rows, local call log queries at `200` rows, and deduplicates blocked call logs within `3,000 ms`.
  - `CallManager` spaces queued IVR DTMF tones at `150 ms` tone + `65 ms` pause (`2,000 ms` for `,`), and caps `"Frequent"` contacts at top `8` and T9 dialpad matches at top `6` (top `3` rendered above the dialpad).
  - `PhoneInCallService` acquires `PROXIMITY_SCREEN_OFF_WAKE_LOCK` with a `4`-hour failsafe timeout (`4 * 60 * 60 * 1000L`) and auto-launches `InCallActivity` once per call phase (`lastAutoLaunchedKey`).
  - `IncomingCallSwipeBar` requires dragging `>= 75%` of half-track travel (`thresholdPx = maxTravelPx * 0.75f`) before answering or declining.
  - All JVM Android tests execute via Robolectric at `@Config(sdk = [34])` rather than SDK `36` (`targetSdk`), relying on Robolectric shadows for OS Telecom roles, providers, and SAF streams.
- **Active Source Code Technical Debt Markers:**
  - **Kotlin / Gradle / Shell source code:** None observed in source tree (`0` markers across `.kt`, `.kts`, and `.sh` files; the only template task marker exists on `app/src/main/res/xml/data_extraction_rules.xml:8`).
