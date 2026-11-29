<!-- spec-baseline-commit: 97fa55e8aebd072ddb1a7ebe96452f84241e475f -->
# MyPhone — Technical Specification

> **Repository:** `/home/dastoor/Projects/MyPhone` (`https://github.com/ddastoor/MyPhone.git`)  
> **Application Package / ID:** `com.myphone.dialer` | **App Label:** `MyPhone`  
> **Synced Version:** `1.4.2` (`VERSION_CODE = 8`)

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
`MyPhone` (installed label `MyPhone`, Android application ID `com.myphone.dialer`) is a standalone, single-process, offline-first Android default Phone application (`RoleManager.ROLE_DIALER`) written in Kotlin and Jetpack Compose for private device installation as a signed APK. It replicates standard Google Phone dialer and active-call capabilities while adding configurable wildcard regular-expression call blocking using `*` (zero or more digits) and `?` (exact single digit), file-based JSON rule backup/restore via Android Storage Access Framework (SAF), Interactive Voice Response (IVR) DTMF sequencing, anti-pocket-pickup swipe call answering, Dual-SIM account selection, and cross-OEM compatibility across Pixel and non-Pixel Android 10–16+ devices (`minSdk = 29`, `targetSdk = 36`).

- **In-Boundary Components:**
  - Android Telecom integration (`InCallService`, `CallScreeningService`, `NotificationCompat.CallStyle`, Dual-SIM account resolver, proximity screen-off wake lock, API 34+ `CallEndpoint` routing with `CallAudioState` fallback).
  - Pure Kotlin domain engines (`PhoneNumberNormalizer`, `WildcardPhoneMatcher`, `CallBlockingEvaluator`, `T9DialerSearchEngine`, `CallLogGrouper`, `DialUriBuilder`).
  - On-device persistence (`SQLiteOpenHelper` database `myphone_dialer.db` + Jetpack `DataStore` preferences `myphone_settings`).
  - System provider bridges (`ContactsContract`, `CallLog.Calls`, `VoicemailContract`, `BlockedNumberContract`, SAF document URIs).
  - Single-activity Compose UI (`MainActivity`) and dedicated lock-screen-capable Compose call UI (`InCallActivity`).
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
| `junit` | `junit:junit` | `4.13.2` | `testImplementation` | Unit test runner & assertions across all 12 test suites |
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
├── AGENTS.md
├── README.md
├── SPEC.md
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
        │   │   │   ├── ContactsRepository.kt
        │   │   │   ├── SettingsRepository.kt
        │   │   │   ├── VoicemailRepository.kt
        │   │   │   └── db/AppDatabaseHelper.kt
        │   │   ├── domain/
        │   │   │   ├── blocking/
        │   │   │   │   ├── CallBlockingEvaluator.kt
        │   │   │   │   ├── PhoneNumberNormalizer.kt
        │   │   │   │   └── WildcardPhoneMatcher.kt
        │   │   │   ├── calllog/CallLogGrouper.kt
        │   │   │   ├── search/T9DialerSearchEngine.kt
        │   │   │   └── telecom/DialUriBuilder.kt
        │   │   ├── telecom/
        │   │   │   ├── Api34CallEndpointHelper.kt
        │   │   │   ├── CallManager.kt
        │   │   │   ├── CallNotificationActionReceiver.kt
        │   │   │   ├── CallNotificationManager.kt
        │   │   │   ├── DefaultDialerHelper.kt
        │   │   │   ├── DialerCallController.kt
        │   │   │   ├── PhoneCallScreeningService.kt
        │   │   │   └── PhoneInCallService.kt
        │   │   └── ui/
        │   │       ├── MainPhoneScreen.kt
        │   │       ├── MainViewModel.kt
        │   │       ├── blocking/BlockedNumbersScreen.kt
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
            ├── data/{BlockedNumbersRepositoryTest.kt,ContactsAndCallLogRepositoryTest.kt}
            ├── domain/blocking/{CallBlockingEvaluatorTest.kt,WildcardPhoneMatcherTest.kt}
            ├── domain/calllog/CallLogGrouperTest.kt
            ├── domain/search/T9DialerSearchEngineTest.kt
            ├── telecom/{CallBlockingServiceIntegrationTest.kt,DefaultDialerAndCompatibilityTest.kt}
            └── ui/{ComposeUiScreensTest.kt,InCallScreenPixelRenderTest.kt,NonPixelCompatibilityUiTest.kt}
```

### Complete File-by-File Responsibility Inventory
Every tracked non-ignored file in the repository is enumerated below:

| Path | Role & Responsibility |
| :--- | :--- |
| `.gitignore` | Excludes IDE files, `.gradle`, `local.properties`, `keystore/`, `*.apk`, `*.idsig`, `/dist`, `/build`, `/captures`, `.cxx` |
| `AGENTS.md` | Workspace-scoped automation rule mandating version bump, `publish-release.sh` verification, commit, push, and GitHub Release after project code/UI/resource/build changes |
| `README.md` | Project overview, install steps, feature catalog, and synced release instructions (`v1.4.2`, 88 tests) |
| `SPEC.md` | Exhaustive code-verified repository technical specification anchored via line-1 `spec-baseline-commit` SHA marker |
| `build.gradle.kts` | Top-level Gradle plugin declarations (`android.application`, `compose.compiler`, `kotlin.serialization`) |
| `settings.gradle.kts` | Configures Google, Maven Central, and Gradle Plugin Portal repositories, Foojay resolver, root project `Phone`, and `:app` module |
| `gradle.properties` | Configures JVM heap (`-Xmx2048m`), build cache, configuration cache, AndroidX, official Kotlin style, and `nonTransitiveRClass` |
| `version.properties` | Single source of truth for app versioning (`VERSION_NAME=1.4.2`, `VERSION_CODE=8`) |
| `gradle/libs.versions.toml` | Version catalog declaring all plugins and library dependencies |
| `gradlew` / `gradlew.bat` | Unix and Windows Gradle `9.1.0` wrapper scripts |
| `gradle/wrapper/gradle-wrapper.jar` / `gradle-wrapper.properties` | Gradle wrapper binary and checksum-validated distribution config |
| `scripts/publish-release.sh` | Automated test, release build, 16 KB `zipalign`, v1/v2/v3 `apksigner` signing, `aapt2` metadata validation, and optional `--publish` GitHub Release script |
| `app/.gitignore` | Ignores `app/build` |
| `app/build.gradle.kts` | Android `:app` module build config (`com.myphone.dialer`, `minSdk 29`, `targetSdk/compileSdk 36`, `releasePrivate` signing, R8 shrinking, 2048 MB test heap) |
| `app/proguard-rules.pro` | R8 keep rules preserving `com.myphone.dialer.**`, annotations/signatures, and `kotlinx.serialization` companion/serializer reflection targets |
| `app/src/main/AndroidManifest.xml` | Declares 18 permissions, `MyPhoneApplication` (`android:label="@string/app_name"` -> `"MyPhone"`, `@style/Theme.Phone`), `MainActivity` (`android:label="@string/app_name"`, `MAIN`, `DIAL`, `VIEW`, `CALL_BUTTON`), `InCallActivity` (`@style/Theme.Phone.InCall`), `PhoneInCallService`, `PhoneCallScreeningService`, `CallNotificationActionReceiver` |
| `app/src/main/kotlin/com/myphone/dialer/MyPhoneApplication.kt` | Defines `AppContainer` manual DI graph and `MyPhoneApplication` entry point initializing notification channels |
| `app/src/main/kotlin/com/myphone/dialer/MainActivity.kt` | Main launcher/dialer activity handling `ROLE_DIALER` prompt on launch, runtime permission prompts, deep-link `tel:`/`CALL_BUTTON`/`calls` intents, and hosting `MainPhoneScreen` |
| `app/src/main/kotlin/com/myphone/dialer/data/db/AppDatabaseHelper.kt` | `SQLiteOpenHelper` (`myphone_dialer.db`, v1) creating 5 local tables (`block_rules`, `blocked_call_logs`, `local_contacts`, `local_call_logs`, `local_voicemails`) and indexes |
| `app/src/main/kotlin/com/myphone/dialer/data/SettingsRepository.kt` | Jetpack DataStore (`myphone_settings`) repository managing 13 typed user preferences with reactive `StateFlow` and synchronous `readSnapshotBlocking()` |
| `app/src/main/kotlin/com/myphone/dialer/data/BlockedNumbersRepository.kt` | Manages wildcard/exact blocking rules, `BlockedNumberContract` sync for exact rules, blocked audit logs, 4s deduplication check, incoming call evaluation, and JSON string/stream/file/SAF-URI export & import |
| `app/src/main/kotlin/com/myphone/dialer/data/ContactsRepository.kt` | Merges OS `ContactsContract` contacts (observed via `ContentObserver`) with SQLite `local_contacts` fallback (negative ID namespace) and normalizes number/name lookups |
| `app/src/main/kotlin/com/myphone/dialer/data/CallLogRepository.kt` | Merges OS `CallLog.Calls` (capped at 300), SQLite `local_call_logs` (capped at 200), and `blocked_call_logs` (3-second deduplication window) |
| `app/src/main/kotlin/com/myphone/dialer/data/VoicemailRepository.kt` | Merges OS `VoicemailContract` rows (`DELETED = 0`) with SQLite `local_voicemails` and supports mark-read and deletion |
| `app/src/main/kotlin/com/myphone/dialer/domain/blocking/PhoneNumberNormalizer.kt` | Sanitizes URIs/percent-escapes/bidi marks/post-dial tokens, maps 65 ISO-3166 country codes (covering 85+ calling code rules/prefixes via ITU shared `+1`/`+7`/`+44` assignments), expands international/national match candidates, and protects 13 emergency numbers |
| `app/src/main/kotlin/com/myphone/dialer/domain/blocking/WildcardPhoneMatcher.kt` | Validates `*`/`?` patterns, rejects raw regex syntax, flags overly broad patterns, compiles anchored JVM regexes, and executes an `O(N * M)` linear two-pointer glob matcher |
| `app/src/main/kotlin/com/myphone/dialer/domain/blocking/CallBlockingEvaluator.kt` | Stateless screening policy engine enforcing outgoing/emergency allowlists, unknown/private toggle, exact-over-contact precedence, optional contact wildcard bypass, and STIR/SHAKEN spam rejection |
| `app/src/main/kotlin/com/myphone/dialer/domain/calllog/CallLogGrouper.kt` | Filters call logs by `RecentsFilter`, collapses consecutive calls matching normalized number + `DayBucket` + `CallDirectionType`, and assigns `TODAY` / `YESTERDAY` / `OLDER` buckets |
| `app/src/main/kotlin/com/myphone/dialer/domain/search/T9DialerSearchEngine.kt` | NFD diacritic-stripping T9 digit mapper and scored search ranker (exact number 10, full name 15, word prefix 20, number prefix 25, initials 30, number substring 50, name substring 60, favorite `-5` boost) |
| `app/src/main/kotlin/com/myphone/dialer/domain/telecom/DialUriBuilder.kt` | Encodes `tel:` URIs with `Uri.fromParts` so `#` in USSD/MMI codes stays `%23`, and detects `*#06#` IMEI queries |
| `app/src/main/kotlin/com/myphone/dialer/telecom/DefaultDialerHelper.kt` | Role checks/requests (`ROLE_DIALER`, `ROLE_CALL_SCREENING`), API-level runtime permission list builder, FSI & battery-exemption checks, and OEM-safe settings fallback launchers |
| `app/src/main/kotlin/com/myphone/dialer/telecom/DialerCallController.kt` | Places calls via `TelecomManager.placeCall` with `ACTION_DIAL` fallback, shows dialog for `*#06#`, logs local outgoing calls when needed, and launches `ACTION_SENDTO` (`smsto:`) intents |
| `app/src/main/kotlin/com/myphone/dialer/telecom/PhoneCallScreeningService.kt` | OS `CallScreeningService` evaluating incoming calls asynchronously in framework thread/callback via `CallBlockingEvaluator` and recording blocks |
| `app/src/main/kotlin/com/myphone/dialer/telecom/PhoneInCallService.kt` | OS `InCallService` (`IN_CALL_SERVICE_RINGING=false` delegating ringing to system `Ringer`), defense-in-depth incoming rejection, foreground `CallStyle` notification management, proximity wake lock management, and deduplicated `InCallActivity` launching |
| `app/src/main/kotlin/com/myphone/dialer/telecom/CallManager.kt` | Process singleton state coordinator bridging `PhoneInCallService` callbacks and `InCallActivity` via `StateFlow<InCallUiState>`, serialized `dtmfChannel` IVR queue, Dual-SIM account resolver, and 1s active-call timer |
| `app/src/main/kotlin/com/myphone/dialer/telecom/Api34CallEndpointHelper.kt` | `@RequiresApi(34)`-isolated `CallEndpoint` state tracker and `requestCallEndpointChange` router with `CallAudioState` fallback |
| `app/src/main/kotlin/com/myphone/dialer/telecom/CallNotificationManager.kt` | Manages silent `myphone_incoming_call_channel` (`IMPORTANCE_HIGH`), `myphone_ongoing_call_channel` (`IMPORTANCE_DEFAULT`), `myphone_missed_channel`, deletes legacy `myphone_incall_channel`, and builds `NotificationCompat.CallStyle` notifications |
| `app/src/main/kotlin/com/myphone/dialer/telecom/CallNotificationActionReceiver.kt` | Internal `BroadcastReceiver` dispatching notification Answer/Decline/Hangup buttons to `CallManager` |
| `app/src/main/kotlin/com/myphone/dialer/ui/MainViewModel.kt` | `AndroidViewModel` exposing repository streams, `groupedCallLogs`, `t9DialpadMatches`, `textSearchContacts`, `frequentContacts`, SAF IO-dispatched rule export/import, and setting mutations |
| `app/src/main/kotlin/com/myphone/dialer/ui/MainPhoneScreen.kt` | Root Compose UI scaffold with Google Phone search bar (`v${BuildConfig.VERSION_NAME}` badge), default dialer prompt banner, active-call return pill, bottom navigation, `SubDestination` views, `DialpadSheet` overlay, and contact modals |
| `app/src/main/kotlin/com/myphone/dialer/ui/blocking/BlockedNumbersScreen.kt` | Two-tab blocking UI (Rules + Blocked calls), SAF `CreateDocument`/`OpenDocument` JSON file export/import launchers, role status chips, live test-number evaluator, and rule add/edit modal |
| `app/src/main/kotlin/com/myphone/dialer/ui/dialpad/DialpadSheet.kt` | Slide-up T9 dialpad with compact-screen adaptation (`<680dp`), local `ToneGenerator` DTMF + haptics, long-press actions (`0->+`, `1->voicemail`, `*->,`, `#->;`), clipboard paste, and 2-tap redial |
| `app/src/main/kotlin/com/myphone/dialer/ui/incall/InCallActivity.kt` | Lockscreen-enabled `ComponentActivity` (`@style/Theme.Phone.InCall`, `showWhenLocked`, `turnScreenOn`, `singleInstance`) configuring transparent light edge-to-edge system bars, pure white window background (`ColorDrawable(AndroidColor.WHITE)`), `decorView.isForceDarkAllowed = false` on API 29+, `ThemeMode.LIGHT` (`dynamicColor = false`), auto-finish when calls end, and volume-key `TelecomManager.silenceRinger()` |
| `app/src/main/kotlin/com/myphone/dialer/ui/incall/InCallScreen.kt` | Pure white (`#FFFFFF`) in-call screen disabling Android GPU Force-Dark on `LocalView.current` (`hostView.isForceDarkAllowed = false`), providing high-contrast dark foreground ink (`InCallOnBackground`), Compose `testTag` selectors across call and IVR surfaces, `IncomingCallSwipeBar` (left-to-right answer, right-to-left decline), white-container light-surface modals (quick SMS decline, audio output chooser, post-dial `;` wait confirmation, Dual-SIM selector), and IVR DTMF keypad + Paste & send |
| `app/src/main/kotlin/com/myphone/dialer/ui/settings/SettingsScreen.kt` | Material 3 settings sections (Call screening, Display, Sounds & calling, Device & background reliability, About showing `BuildConfig.VERSION_NAME`/`VERSION_CODE`) |
| `app/src/main/kotlin/com/myphone/dialer/ui/tabs/FavoritesScreen.kt` | 3-column Favorites grid, Frequents list, and quick-add favorite contact dialog |
| `app/src/main/kotlin/com/myphone/dialer/ui/tabs/RecentsScreen.kt` | Filter chips, `Today`/`Yesterday`/`Older` sections, expandable call rows with inline action chips, and grouped call-details dialog |
| `app/src/main/kotlin/com/myphone/dialer/ui/tabs/ContactsScreen.kt` | Alphabetical A–Z grouped contacts list, `ContactDetailSheet` modal bottom sheet, and `CreateEditContactDialog` |
| `app/src/main/kotlin/com/myphone/dialer/ui/tabs/VoicemailScreen.kt` | Visual voicemail list, simulated linear playback scrubber, transcription display, dial-back, and speed-dial voicemail button |
| `app/src/main/kotlin/com/myphone/dialer/ui/components/ContactAvatar.kt` | Exports `ContactAvatar` monogram composable and `PhoneDisplayFormatter` number/timestamp/duration formatter |
| `app/src/main/kotlin/com/myphone/dialer/ui/theme/{Color.kt,Theme.kt,Type.kt}` | Google Blue light/dark Material 3 palettes, dedicated pure-white `InCall*` surface/container/swipe-track/dark-ink tokens (`Color.kt`), API 31+ dynamic color switch, typography scale, and semantic call status colors |
| `app/src/main/res/drawable/*`, `mipmap-*/*`, `values/{strings.xml,themes.xml}`, `xml/{backup_rules.xml,data_extraction_rules.xml}` | Adaptive vector & WebP launcher icons, notification phone vector icon, channel/app strings (`MyPhone`), Force-Dark-disabled `Theme.Phone` and pure-white-window `Theme.Phone.InCall` styles (`themes.xml`), and unreferenced Android backup XML templates |
| `app/src/test/kotlin/com/myphone/dialer/**/*Test.kt` | 12 JUnit + Robolectric + Compose UI test files containing 88 automated tests covering matcher, normalizer, blocking, T9, grouper, repositories, telecom services, launch intents, installed `MyPhone` application & launcher icon label verification, WCAG AA contrast, Force-Dark opt-out, native `#FFFFFF` pixel rendering, and both Pixel & compact UI viewports |

---

## 4. System Architecture & Execution Lifecycle

### Application Bootstrap & Dependency Graph
`MyPhoneApplication.onCreate()` executes sequentially on process startup:
1. Instantiates `AppContainer(application)`, constructing singletons in dependency order:
   - `databaseHelper = AppDatabaseHelper(application)` (`myphone_dialer.db`)
   - `settingsRepository = SettingsRepository(application)` (starts collecting `myphone_settings` DataStore on `CoroutineScope(SupervisorJob() + Dispatchers.IO)`)
   - `blockedNumbersRepository = BlockedNumbersRepository(application, databaseHelper, settingsRepository)` (performs synchronous initial read `refresh()`)
   - `contactsRepository = ContactsRepository(application, databaseHelper)` (registers `ContentObserver` on `ContactsContract.Contacts.CONTENT_URI` if `READ_CONTACTS` is granted, then reads system + local contacts)
   - `callLogRepository = CallLogRepository(application, databaseHelper, contactsRepository, blockedNumbersRepository)` (registers `ContentObserver` on `CallLog.Calls.CONTENT_URI` if `READ_CALL_LOG` is granted, then merges logs)
   - `voicemailRepository = VoicemailRepository(application, databaseHelper, contactsRepository)` (reads system + local voicemails)
2. Calls `CallNotificationManager.ensureChannels(this)` to immediately purge legacy sound-enabled `myphone_incall_channel` and ensure silent `CallStyle` channels exist prior to any incoming call.

### Activity & Service Lifecycles
- **`MainActivity`:**
  1. `enableEdgeToEdge()`, parses incoming `Intent` (`ACTION_OPEN_DIALPAD`, `CALL_BUTTON`, `ACTION_DIAL`, `ACTION_VIEW`) into `MainViewModel`.
  2. Observes `settingsFlow`; runs once per saved instance (`rememberSaveable` `hasPromptedDefaultOnLaunch`) via `LaunchedEffect(Unit)`: if `!DefaultDialerHelper.isDefaultDialer(this)`, launches the system `ROLE_DIALER` chooser (`defaultDialerLauncher`), which triggers `requestMissingPermissions()` in its result callback; otherwise calls `requestMissingPermissions()` directly.
  3. Registers a `LifecycleEventObserver` for `ON_RESUME` to invoke `mainViewModel.refreshAll()` whenever the user returns from system settings, role choosers, or other apps.
- **`PhoneCallScreeningService`:** Bound transiently by Android Telecom for `CallScreeningService.SERVICE_INTERFACE` when an incoming call arrives; executes `screenCallValues(rawHandle, isIncoming, presentation, verificationStatus)` and calls `respondToCall(callDetails, response)`.
- **`PhoneInCallService`:** Bound by Android Telecom for `InCallService.SERVICE_INTERFACE` whenever the app holds `ROLE_DIALER` and a call exists:
  - `onCreate()` attaches `this` to `CallManager`.
  - `onCallAdded(call)` checks `call.state == Call.STATE_RINGING && shouldRejectIncomingAtInCallLayer(call)`. If blocked, rejects the call immediately (`Call.REJECT_REASON_UNWANTED` on API 30+, deprecated `reject(false, null)` on API 29) and returns without notifying UI. Otherwise registers the call in `CallManager.onCallAdded(call, applicationContext)`.
  - `onCallStateUpdated(primaryCall)` updates/starts the `FOREGROUND_SERVICE_TYPE_PHONE_CALL` notification (falling back to `NotificationManagerCompat.notify` if `startForeground` throws), auto-launches `InCallActivity` once per call phase (`"${id}:ringing"` or `"${id}:dialing"` via `lastAutoLaunchedKey`), and updates `PROXIMITY_SCREEN_OFF_WAKE_LOCK`.
  - `onDestroy()` clears `lastAutoLaunchedKey`, releases proximity wake lock (`RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY`), and detaches from `CallManager`.
- **`InCallActivity`:** Uses `theme="@style/Theme.Phone.InCall"`, `launchMode="singleInstance"`, `excludeFromRecents="true"`, `showWhenLocked="true"`, `turnScreenOn="true"`. Configures `enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT), navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT))`, sets `window.decorView.isForceDarkAllowed = false` on API 29+ (`Build.VERSION_CODES.Q`), applies `window.setBackgroundDrawable(ColorDrawable(AndroidColor.WHITE))`, pins `MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false)` regardless of the user's dark-theme preference, collects `CallManager.uiState` (calling `finish()` via `LaunchedEffect` when `hasActiveOrRingingCall` becomes `false`), and intercepts `KEYCODE_VOLUME_DOWN`/`KEYCODE_VOLUME_UP` during ringing to call `TelecomManager.silenceRinger()`.

### Concurrency & State Synchronization Model
- **UI State Flows (`MainViewModel`):** Combines repository `StateFlow` streams using `combine` + `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())` on the main thread for `groupedCallLogs`, `t9DialpadMatches`, `textSearchContacts`, and `frequentContacts`.
- **Disk & Provider IO (`BlockedNumbersScreen` / `MainViewModel`):** SAF file `exportRulesToUri` and `importRulesFromUri` run inside `withContext(Dispatchers.IO)` triggered from `rememberCoroutineScope()`. SQLite queries in repositories run synchronously inside repository methods invoked on launch/refresh callers; DataStore updates run inside `viewModelScope.launch` and `SettingsRepository`'s `SupervisorJob() + Dispatchers.IO` scope.
- **In-Call Coordinator (`CallManager`):** Uses `CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)`:
  - Serializes all IVR DTMF playback through an unbounded `Channel<Char>` consumer loop (`dtmfChannel`): `,` delays `2000 ms`; valid DTMF chars (`0-9`, `*`, `#`, `A-D`) call `playDtmfTone` for `150 ms`, `stopDtmfTone`, then `65 ms` inter-tone gap.
  - Runs an active-call 1-second timer coroutine (`timerJob`) computing elapsed seconds from `connectTimeMillis`.

### System Topology & Critical Flows (Mermaid)

```mermaid
flowchart TD
    UI["MainActivity & MainPhoneScreen"] --> VM["MainViewModel"]
    VM --> REPOS["Repositories (Contacts, CallLog, Voicemail, BlockedNumbers, Settings)"]
    REPOS --> SQLITE["AppDatabaseHelper (myphone_dialer.db)"]
    REPOS --> DS["SettingsRepository DataStore (myphone_settings)"]
    REPOS --> SYS["Android Providers (ContactsContract, CallLog, Voicemail, BlockedNumberContract, SAF)"]
    SCREEN["PhoneCallScreeningService"] --> REPOS
    SCREEN --> EVAL["CallBlockingEvaluator & WildcardPhoneMatcher"]
    INCALL_SVC["PhoneInCallService"] --> EVAL
    INCALL_SVC --> CM["CallManager Singleton"]
    INCALL_SVC --> NOTIF["CallNotificationManager (Silent CallStyle)"]
    NOTIF --> RCVR["CallNotificationActionReceiver"]
    RCVR --> CM
    CM --> INCALL_UI["InCallActivity & InCallScreen"]
    NOTIF --> INCALL_UI
    DIAL["DialerCallController"] --> TELECOM["Android TelecomManager & System Ringer"]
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
- **Schema Version:** `1` (`DATABASE_VERSION = 1`)
- **Migration Strategy:** `onUpgrade` simply invokes `onCreate(db)` using `CREATE TABLE IF NOT EXISTS` and `CREATE INDEX IF NOT EXISTS`; no destructive `ALTER`/`DROP` migrations exist yet because schema version remains `1`.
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
| `blocked_call_logs` | `normalized_number` | `TEXT` | `NOT NULL` | None | Sanitized handle used by `wasRecentlyBlocked` |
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
| `local_voicemails` | `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT` | Auto | Exposed as `-id` in `VoicemailItem` |
| `local_voicemails` | `number` | `TEXT` | `NOT NULL` | None | Sender phone number |
| `local_voicemails` | `sender_name` | `TEXT` | Nullable | `NULL` | Optional cached sender display name |
| `local_voicemails` | `timestamp_millis` | `INTEGER` | `NOT NULL` | None | Epoch ms voicemail timestamp |
| `local_voicemails` | `duration_seconds` | `INTEGER` | `NOT NULL` | `0` | Voicemail length in seconds |
| `local_voicemails` | `transcription` | `TEXT` | `NOT NULL` | `''` | Visual voicemail transcript |
| `local_voicemails` | `is_read` | `INTEGER` | `NOT NULL` | `0` | Read status (`0`/`1`) |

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
    BLOCK_RULES ||--o{ BLOCKED_CALL_LOGS : "logged via matched_rule_id (logical)"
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

### Block Rules File Exchange JSON Format (`BlockedNumbersRepository`)
- **Suggested Export Filename:** `"myphone-block-rules.json"` (`BlockedNumbersRepository.DEFAULT_EXPORT_FILENAME`)
- **Json Serializer Settings:** `prettyPrint = true`, `ignoreUnknownKeys = true`, `encodeDefaults = true`
- **Import Size Limit:** `5 * 1024 * 1024` bytes (`5 MB`, `BlockedNumbersRepository.MAX_IMPORT_BYTES`)
- **DTOs:**
  - `ExportedRulesPayload(val version: Int = 1, val rules: List<ExportedRuleDto>)`
  - `ExportedRuleDto(val rawPattern: String, val label: String = "", val enabled: Boolean = true)`

### Core Domain Models, Sealed Interfaces & Enums
- **Blocking Domain (`domain/blocking`):** `RuleKind` (`EXACT`, `WILDCARD`), `PatternValidationResult` (`Valid`, `Invalid`), `BlockRule`, `BlockingSettings`, `IncomingCallContext`, `BlockReason` (`UNKNOWN_OR_PRIVATE`, `EXACT_RULE`, `WILDCARD_PATTERN`, `SUSPECTED_SPAM`), `BlockDecision` (`Allowed`, `Blocked`).
- **Call Log Domain (`domain/calllog`):** `CallDirectionType` (`INCOMING`, `OUTGOING`, `MISSED`, `REJECTED`, `BLOCKED`, `VOICEMAIL`), `RecentsFilter` (`ALL`, `MISSED`, `CONTACTS`, `BLOCKED`), `DayBucket` (`TODAY`, `YESTERDAY`, `OLDER`), `CallLogEntry`, `GroupedCallLogItem`.
- **Search Domain (`domain/search`):** `SearchableContact`, `T9MatchResult`.
- **Data Models (`data`):** `BlockedCallLog`, `AddRuleResult` (`Success`, `ValidationError`, `Duplicate`), `ImportResult(imported, skippedDuplicates, invalid)`, `ContactPhone`, `PhoneContact`, `VoicemailItem`, `ThemeMode` (`SYSTEM`, `LIGHT`, `DARK`), `ContactSortOrder` (`FIRST_NAME`, `LAST_NAME`), `NameDisplayFormat` (`FIRST_LAST`, `LAST_FIRST`), `AppSettings`.
- **Telecom & UI State (`telecom`, `ui`):** `AudioRouteOption` (`EARPIECE("Phone")`, `SPEAKER("Speaker")`, `BLUETOOTH("Bluetooth")`, `WIRED_HEADSET("Headset")`), `SimAccountOption`, `ManagedCallUi`, `InCallUiState`, `PhoneTab` (`FAVORITES`, `RECENTS`, `CONTACTS`, `VOICEMAIL`), `SubDestination` (`NONE`, `BLOCKED_NUMBERS`, `SETTINGS`, `CALL_HISTORY`).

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
| Main Shell (`MainPhoneScreen`) | `subDestination == SubDestination.NONE` | Search bar with `"v${BuildConfig.VERSION_NAME}"` clickable badge (opens Settings), 3-dot overflow menu (`Call history`, `Blocked numbers & patterns`, `Settings`), conditional active-call green return banner, conditional `"Set default"` banner, `NavigationBar`, dialpad FAB, overlay `SearchResultsOverlay` when `searchQuery.isNotBlank()` |
| Tab 1: Favorites (`FavoritesScreen`) | `PhoneTab.FAVORITES` | 3-column grid of `isFavorite` contacts (tap calls, long-press opens `ContactDetailSheet`), Frequents list (top 8 non-favorite contacts ordered by non-blocked call count), empty-state prompt, `"Add to favorites"` modal dialog |
| Tab 2: Recents (`RecentsScreen`) | `PhoneTab.RECENTS` (default tab) | `RecentsFilter` chips (`All`, `Missed`, `Contacts`, `Blocked`), `Today`/`Yesterday`/`Older` headers, collapsible call rows revealing `Message`, `Add contact` (when `cachedName` blank), `Block / Pattern`, `Details` dialog (up to 8 entries), `Copy`, `Edit`, and `Delete` (deletes all entries in group) |
| Tab 3: Contacts (`ContactsScreen`) | `PhoneTab.CONTACTS` | `"Create new contact"` button, alphabetical `A`–`Z` and `#` sections honoring `ContactSortOrder` (`FIRST_NAME` vs `LAST_NAME`), `ContactDetailSheet` (favorite toggle, edit, multi-number SMS/call, last 3 recent calls, Block/Unblock exact number, Delete), `CreateEditContactDialog` |
| Tab 4: Voicemail (`VoicemailScreen`) | `PhoneTab.VOICEMAIL` | Visual voicemail list, `"Dial *86"` / `"Call Voicemail"` button, simulated linear progress bar (`LaunchedEffect` advancing `0.05f` every `150 ms` up to `1.0f`), callback & delete actions, transcription body |
| Overlay: `DialpadSheet` | `dialpadOpen == true` | Live `T9MatchResult` list (top 3 shown), `"Create new contact"`, clipboard paste button when input empty, `0-9/*/#` keypad (`0` long-press `+`, `1` long-press calls `voicemailNumber`, `*` long-press `,`, `#` long-press `;`), backspace/long-press clear, green Call button (2-tap redial populates `lastOutgoingNumber` when input empty) |
| Sub-view: `BlockedNumbersScreen` | `SubDestination.BLOCKED_NUMBERS` | Two tabs (`Rules (N)`, `Blocked calls (N)`), top-bar SAF buttons (`"Export rules to file"` via `CreateDocument("application/json")`, `"Import rules from file"` via `OpenDocument()`), role status chips, `Unknown` & `Allow saved contacts past wildcards` switches, live `"Test a phone number"` evaluator (`simulate contacts`), rule list with kind badge (`WILDCARD`/`EXACT`), match count, switch, edit/delete buttons, FAB `AddOrEditBlockRuleDialog` with preset chips (`+1800*`, `1800*`, `*9999`, `555????`) & live regex preview |
| Sub-view: `SettingsScreen` | `SubDestination.SETTINGS` | Sections: *Call screening & blocking* (nav to Blocked Numbers, Caller & Spam ID toggle, Filter suspected spam toggle, conditional role prompts), *Display options* (Theme dialog `System`/`Light`/`Dark`, API 31+ Dynamic Color toggle, Sort by last name), *Sounds & calling* (Dialpad tones, Haptics, Quick responses multiline editor, Voicemail number editor, Calling accounts, System sound settings), *Device & background reliability* (Battery optimization status + OEM intent launcher, API 34+ Full-screen intent status), *About* (`v${BuildConfig.VERSION_NAME}` / build `${BuildConfig.VERSION_CODE}`) |
| Sub-view: `CALL_HISTORY` | `SubDestination.CALL_HISTORY` | Full `RecentsScreen` view with top-bar `"Clear history"` confirmation dialog |
| Call Window (`InCallScreen`) | Active `InCallActivity` | Pure white `#FFFFFF` root surface (`InCallBackgroundTop`, `testTag("incall_screen_root")`) enforcing `SideEffect { hostView.isForceDarkAllowed = false }` (API 29+) and `CompositionLocalProvider(LocalContentColor provides InCallOnBackground)` across incoming, outgoing, active, hold, IVR keypad, and call-ended states; secondary held-call swap pill (`incall_held_banner`); caller labels (`incall_status_label`, `incall_contact_avatar`, `incall_caller_title`, `incall_caller_subtitle`); Incoming state: `"Message"` quick SMS dialog (`incall_quick_reply_button`) + `IncomingCallSwipeBar` (`incoming_call_swipe_bar`, `incall_swipe_hint`, `thresholdPx = maxTravelPx * 0.75f`, drag right answers, drag left declines, taps/short drags snap back); Active/Dialing/Holding state: 2-row action grid (`incall_action_mute`, `incall_action_keypad`, `incall_action_audio`, `incall_action_add_call`, `incall_action_hold`, `incall_action_merge` or `incall_action_swap`) + Red End FAB (`incall_end_call_button`); Ended fallback state (`incall_ended_container`, `incall_call_ended_text`); IVR mode: compact header, entered DTMF sequence bar, `Clear`, clipboard `"Paste & send"`, 3x4 DTMF pad (`incall_ivr_keypad`, keys `incall_ivr_key_<digit>`) with sublabels, concurrent `Mute` + `AudioRoute` + `End call` + `"Hide keypad"` (`incall_hide_keypad_button`); Modals: pure white (`Color.White`) `AlertDialog` containers with light option cards (`GoogleSurfaceContainerLowLight` / `GoogleBluePrimaryContainerLight`) for audio output selector, `"Send IVR tones?"` post-dial `;` dialog, quick SMS decline replies, and Dual-SIM `"Choose SIM for this call"` dialog with `"Set as default for calls"` |

**In-Call Visual Theme & Palette (`values/themes.xml` & `ui/theme/Color.kt`):**
- **`Theme.Phone` (`parent="android:Theme.Material.Light.NoActionBar"`):** Sets `<item name="android:forceDarkAllowed">false</item>` application-wide.
- **`Theme.Phone.InCall` (`parent="Theme.Phone"`):** Sets `<item name="android:forceDarkAllowed">false</item>` and `<item name="android:windowBackground">@android:color/white</item>` on `InCallActivity`.
- **`InCall*` Color Tokens (`Color.kt`):** `InCallBackgroundTop`, `InCallBackgroundMiddle`, `InCallBackgroundBottom`, and `InCallSwipePuckContainer` (`0xFFFFFFFF`); `InCallOnBackground` (`GoogleOnSurfaceLight` `0xFF1F1F1F`), `InCallOnBackgroundSecondary` (`GoogleOnSurfaceVariantLight` `0xFF444746`), and `InCallStatusAccent` (`GoogleBluePrimaryLight` `0xFF0B57D0`); `InCallBannerContainer` (`0xFFE8EEF7`), `InCallButtonContainer` and `InCallKeypadKeyContainer` (`0xFFE9EEF6`), `InCallButtonActiveContainer` (`GoogleBluePrimaryLight`), `InCallButtonActiveContent` (`0xFFFFFFFF`), `InCallButtonDisabledContainer` (`0xFFF3F6FB`), `InCallButtonDisabledContent` (`0x611F1F1F`), `InCallSwipeTrackContainer` (`0xFFE5EAF2`), `InCallSwipeAnswerTrackTint` (`0xFFC4EED0`), and `InCallSwipeDeclineTrackTint` (`0xFFFFDAD6`).

---

## 7. Core Domain Logic, Algorithms & Workflows

### Phone Number Normalization (`PhoneNumberNormalizer.kt`)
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
3. `isEmergencyNumber(raw)`: Checks `sanitized` and `sanitized.removePrefix("+")` against `EMERGENCY_NUMBERS` (`911`, `112`, `999`, `000`, `100`, `101`, `102`, `108`, `110`, `118`, `119`, `122`, `9911`).

### Wildcard Pattern Validation & Linear Matcher (`WildcardPhoneMatcher.kt`)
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

### Call Screening Policy & Precedence (`CallBlockingEvaluator.evaluate`)
Evaluated identically in `PhoneCallScreeningService`, `PhoneInCallService.shouldRejectIncomingAtInCallLayer`, and `BlockedNumbersScreen`'s live `"Test a phone number"` card:
1. Outgoing calls (`!context.isIncoming`) -> **Allowed**.
2. Emergency numbers (`context.isEmergency || PhoneNumberNormalizer.isEmergencyNumber`) -> **Allowed**.
3. Unidentified / restricted handles (`presentation != PRESENTATION_ALLOWED || sanitized.isEmpty()`):
   - **Blocked (`UNKNOWN_OR_PRIVATE`)** if `settings.blockUnknownPrivate == true`; otherwise **Allowed** (never matched against `*`).
4. Enabled `RuleKind.EXACT` rules -> **Blocked (`EXACT_RULE`)** (applies even to saved contacts).
5. Enabled `RuleKind.WILDCARD` rules (skipped when `context.isSavedContact && settings.allowContactsBypassPatterns`) -> **Blocked (`WILDCARD_PATTERN`)**.
6. STIR/SHAKEN network spam flag (`settings.filterSuspectedSpam && verificationStatus == Connection.VERIFICATION_STATUS_FAILED`) -> **Blocked (`SUSPECTED_SPAM`)**.
7. Default -> **Allowed**.

### Dual-Layer Enforcement & Audit Deduplication
- `PhoneCallScreeningService.screenCallValues` and `PhoneInCallService.shouldRejectIncomingAtInCallLayer` both invoke `BlockedNumbersRepository.wasRecentlyBlocked(rawNumber, windowMillis = 4_000L)` before calling `recordBlockedCall` + `callLogRepository.refresh()`, ensuring that if both Telecom layers screen the same call within 4 seconds, only one `blocked_call_logs` audit row and one `match_count` increment are recorded.
- `BlockedNumbersRepository.syncExactNumberToSystem` mirrors enabled `RuleKind.EXACT` numbers into Android's `BlockedNumberContract.BlockedNumbers` provider whenever the app holds `ROLE_DIALER` and `canCurrentUserBlockNumbers(context)` is `true` (errors swallowed via `runCatching`).

### Block Rule JSON File Export & Import (`BlockedNumbersRepository`)
- `exportRulesToUri(contentResolver, uri)` handles `file://` URIs directly via `FileOutputStream(file, false)` (truncating overwrites) and SAF `content://` URIs by trying `openOutputStream(uri, "wt")`, then `"w"`, then default mode, encoding UTF-8 `ExportedRulesPayload` via `encodeExportPayload`.
- `importRulesFromStream(inputStream)` buffers up to `MAX_IMPORT_BYTES + 1` bytes in 8 KB chunks (failing cleanly if `> 5 MB`), decodes UTF-8, strips optional BOM `\uFEFF`, rejects blank content or malformed JSON (`SerializationException`), and applies each DTO via `addRule` to return exact `ImportResult(imported, skippedDuplicates, invalid)`.

### T9 Dialpad Search & Call Log Grouping
- **`T9DialerSearchEngine.search(queryDigits, contacts)`:**
  - Strips diacritics via `Normalizer.Form.NFD` + `\p{InCombiningDiacriticalMarks}+`.
  - Maps `a-z` to ITU keypad `'2'..'9'`, `'+'` to `'0'`, keeping digits/`*`/`#`.
  - Computes lowest best score across phone matching (`10` exact, `25` prefix, `50` contains) and name matching (`15` full T9 prefix, `20` any word start prefix, `30` initials prefix, `60` substring), subtracts `5` favorite boost, and sorts by `(score ASC, displayName lowercase ASC)`.
- **`CallLogGrouper.group`:** Sorts descending by `timestampMillis`, assigns `TODAY` / `YESTERDAY` / `OLDER`, and merges strictly adjacent entries matching `(dayBucket, normalizedNumber without leading '+', CallDirectionType)`. Note: empty/unknown numbers generate unique keys `"unknown_${entry.id}"` so unidentified calls are never collapsed together.

### Outbound USSD / IVR Dialing & Anti-Pocket-Pickup Swipe
- **`DialUriBuilder` & `DialerCallController`:** Intercepts `*#06#` (`isImeiCheckCode`) to display an informational dialog instead of dialing; encodes other USSD/MMI hashes (`*123#`) and IVR pause/wait strings (`+18005551234,1;99#`) via `Uri.fromParts("tel", cleaned, null)`.
- **`IncomingCallSwipeBar`:** Computes `maxTravelPx = ((trackWidthPx - puckSizePx - insetPx * 2f) / 2f).coerceAtLeast(1f)` and `thresholdPx = maxTravelPx * 0.75f`. Single clicks, vertical swipes, and short horizontal pocket brushes (`abs(finalOffset) < thresholdPx`) animate smoothly back to `0f` (`tween(180ms)`) without answering or declining.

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
| **Call Log & Voicemail Providers (`CallLog.Calls`, `VoicemailContract`)** | `CallLog.Calls.CONTENT_URI`, `VoicemailContract.Voicemails.CONTENT_URI`, `ContentObserver` | Capped queries (`300` system call logs), unified with local SQLite tables, 3s deduplication window between system `BLOCKED_TYPE` and `blocked_call_logs` |
| **Storage Access Framework (`ActivityResultContracts`)** | `CreateDocument("application/json")`, `OpenDocument()`, `ContentResolver.openInputStream`/`openOutputStream` | Launches OpenDocument with `["application/json", "text/plain", "application/octet-stream", "*/*"]` for OEM file manager compatibility; shows snackbar on `ActivityNotFoundException` or IO errors |
| **Telephony, Audio, Haptics & WakeLock** | `TelephonyManager` (`networkCountryIso`/`simCountryIso`), `ToneGenerator(STREAM_DTMF)`, `PowerManager` (`PROXIMITY_SCREEN_OFF_WAKE_LOCK`), `AudioManager`/`RingtoneManager` | `PROXIMITY_SCREEN_OFF_WAKE_LOCK` guarded by `isWakeLockLevelSupported` and acquired with 4-hour max timeout; `ToneGenerator` creation/release wrapped in `runCatching` |
| **OEM Settings Fallback Chains (`DefaultDialerHelper`)** | Calling accounts, Battery optimization (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`), Full-screen intent (`ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT`), Notification & Sound settings | `launchFirstResolvable` tries specific settings actions down to `ACTION_APPLICATION_DETAILS_SETTINGS` and `ACTION_SETTINGS` so non-Pixel OEM skins never crash on missing vendor activities |

---

## 10. Configuration, Environment Variables & Feature Flags

All environment variables, build properties, version metadata keys, and runtime settings keys present in the repository are listed below:

| Name / Key | Source File | Type | Required | Default Value | Exact Effect |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `VERSION_NAME` | `version.properties` | `String` (SemVer) | Yes | `"1.4.2"` | Sets `android.defaultConfig.versionName`, `BuildConfig.VERSION_NAME`, APK output filename `dist/MyPhone-v<VERSION_NAME>.apk`, and UI/Settings version labels |
| `VERSION_CODE` | `version.properties` | `Int` | Yes | `8` | Sets `android.defaultConfig.versionCode` and `BuildConfig.VERSION_CODE`; validated by `publish-release.sh` via `aapt2 dump badging` |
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

### Automated Test Suite Inventory (88 Tests Total)
Executed via `./gradlew testDebugUnitTest` (uses Robolectric `4.16.1` at `@Config(sdk = [34])`, `isIncludeAndroidResources = true`, `isReturnDefaultValues = true`, `maxHeapSize = "2048m"`):

| Test Suite File | Test Runner / Viewport | Count | Verified Behaviors & Edge Cases |
| :--- | :--- | :--- | :--- |
| `domain/blocking/WildcardPhoneMatcherTest.kt` | JUnit4 (pure JVM) | `21` | Exact anchoring, leading/trailing/middle/multiple `*`, `*` collapse, exact-count `?`, `+9198????????`, 4-digit `????` vs `+123`, literal `+` regex escaping, invalid char/regex rejection, broad-pattern warnings, `tel:`/`sip:`/percent-encoding/bidi mark/post-dial sanitization, 65-country code expansion without cross-country bleed, `O(N*M)` `<20ms` ReDoS check, glob vs anchored regex equivalence, null/empty/whitespace never match `*`, 15-digit E.164 max boundary |
| `domain/blocking/CallBlockingEvaluatorTest.kt` | JUnit4 (pure JVM) | `6` | Emergency numbers allowed under `*`/`911`/`112`/failed verification, outgoing never blocked, unknown/private toggle behavior, disabled rules ignored, saved-contact wildcard bypass vs exact-block override, STIR/SHAKEN spam rejection |
| `domain/calllog/CallLogGrouperTest.kt` | JUnit4 (pure JVM) | `2` | Consecutive same-number/type/day merging, `TODAY`/`YESTERDAY`/`OLDER` bucketing, `RecentsFilter` filtering |
| `domain/search/T9DialerSearchEngineTest.kt` | JUnit4 (pure JVM) | `3` | Full T9 name/word-start/diacritic NFD search (`José` -> `5673`), phone exact vs substring ranking, plain-text search |
| `telecom/DefaultDialerAndCompatibilityTest.kt` | Robolectric SDK 34 | `14` | `DialUriBuilder` USSD `#` percent-encoding and IVR `,`/`;` preservation, `RoleManager.ROLE_DIALER` chooser launch & held detection, API 29 vs API 33+ runtime permission sets, `ACTION_DIAL` constant check, OEM settings fallback intent chains, `PowerManager` battery exemption, `BuildConfig` vs `version.properties` sync check, `CallManager.sanitizeDtmfSequence`, `IN_CALL_SERVICE_RINGING=false` manifest check, `CallNotificationManager` legacy channel purge & silent `CallStyle` channels, single `InCallActivity` launch deduplication, installed app & `MAIN`/`LAUNCHER` `MainActivity` icon labels resolving to `"MyPhone"` |
| `data/BlockedNumbersRepositoryTest.kt` | Robolectric SDK 34 | `8` | Rule CRUD/deduplication/toggling, blocked call logging + match-count increment + 4s window check, JSON string round-trip, DataStore settings persistence, file export/import preserving enabled & labels, `Uri.fromFile` + `ShadowContentResolver` `content://` streams, overwrite truncation over 4 KB padding, UTF-8 BOM + empty + corrupt + missing + `>5 MB` stream + mixed valid/duplicate/invalid JSON |
| `data/ContactsAndCallLogRepositoryTest.kt` | Robolectric SDK 34 | `2` | Local SQLite contact save/lookup/favorite/edit/delete & normalized `(415) 555-0101` lookup, local call logging merged with blocked call log entries |
| `telecom/CallBlockingServiceIntegrationTest.kt` | Robolectric SDK 34 | `2` | `PhoneCallScreeningService.screenCallValues` rejecting matching `*`/`?` rules, allowing valid callers & emergency `911` even with `*` rule, updating `matchCount` and `CallLogRepository` |
| `MainActivityDefaultDialerLaunchTest.kt` | Robolectric SDK 34 (`411x914`) | `3` | Launches `ROLE_DIALER` chooser when not default, suppresses role chooser when already default, `ACTION_DIAL` `tel:` URI opens formatted dialpad |
| `ui/ComposeUiScreensTest.kt` | Robolectric SDK 34 (`411x914` Pixel) | `13` | `BlockedNumbersScreen` wildcard rules + live tester, end-to-end SAF `CreateDocument`/`OpenDocument` export/import + picker cancel + corrupt file snackbar using `LocalActivityResultRegistryOwner`, `MainPhoneScreen` tabs/version badge/banner, `DialpadSheet` digits & Call trigger, `InCallScreen` swipe bar rejecting taps/short drags/vertical rubs, left-to-right answer + right-to-left decline gestures, quick SMS decline dialog, WCAG AA `>= 4.5:1` contrast tokens, pure white `#FFFFFF` surface & dark ink across incoming/outgoing/active/hold/IVR/ended states in dark theme, white-container light dialogs, and `InCallActivity` night-mode `Theme.Phone.InCall` + `forceDarkAllowed = false` + white window + light system bars |
| `ui/InCallScreenPixelRenderTest.kt` | Robolectric SDK 34 (`411x914` Pixel, Native Graphics) | `4` | Native `Bitmap`/`Canvas` pixel rendering assertions verifying exact `#FFFFFF` pixels (never `#000000`, `#131314`, `#101926`, or `#0E1A2B`) and `isForceDarkAllowed == false` across incoming (`STATE_RINGING`/`STATE_SIMULATED_RINGING`), outgoing (`STATE_DIALING`/`STATE_CONNECTING`/`STATE_SELECT_PHONE_ACCOUNT` + Dual-SIM), active, IVR keypad, holding, ended, and `-night` `InCallActivity` window interiors |
| `ui/NonPixelCompatibilityUiTest.kt` | Robolectric SDK 34 (`360x640` compact) | `10` | Compact 16:9 `DialpadSheet` & `MainPhoneScreen` rendering, Dual-SIM account picker + selection callback, IVR keypad layout & ordered DTMF emission, `;` post-dial `"Send IVR tones?"` confirmation dialog, 2-tap redial populating last outgoing number, swipe-to-answer on `360x640`, and compact `360x640` dark-theme pure white `#FFFFFF` background + `isForceDarkAllowed == false` + dark ink checks for outgoing, Dual-SIM, and incoming calls |

All `88` unit and Robolectric tests (`21 + 6 + 2 + 3 + 14 + 8 + 2 + 2 + 3 + 13 + 4 + 10`) execute locally on JVM without requiring an Android emulator; `app/src/androidTest` does not exist (`0` instrumented tests).

---

## 13. Known Constraints, Quirk Behaviors & Technical Debt

- **Declared But Unused Dependencies:** `app/build.gradle.kts` and `gradle/libs.versions.toml` declare `androidx-navigation3-runtime`, `androidx-navigation3-ui`, `androidx-lifecycle-viewmodel-navigation3`, and `androidx-test-espresso-core`, none of which are imported in `app/src/main` (`MainPhoneScreen` navigates via `PhoneTab` / `SubDestination` state enums) or `app/src/test`.
- **Unreferenced XML Backup Templates:** `AndroidManifest.xml` does not specify `android:fullBackupContent` or `android:dataExtractionRules`, leaving `app/src/main/res/xml/backup_rules.xml` and `app/src/main/res/xml/data_extraction_rules.xml` unreferenced Android Studio starter templates. Line 8 of `app/src/main/res/xml/data_extraction_rules.xml` contains the sole template task-comment marker in the repository.
- **Unwired / Simulated Features:**
  - `VoicemailScreen` simulates voicemail audio playback progress with a coroutine loop (`progress += 0.05f` every `150 ms`) rather than playing a real `VoicemailContract` audio stream via `MediaPlayer`.
  - `SettingsRepository` persists `name_display_format` (`KEY_NAME_FORMAT`), `show_caller_and_spam_id` (`KEY_CALLER_ID_SPAM`), and `default_country_iso_override` (`KEY_COUNTRY_ISO_OVERRIDE`), of which `name_display_format` has no UI setting row or formatter consumer yet, and `showCallerAndSpamId` has a UI toggle without gating `ContactsRepository` lookup in `CallManager`.
  - `CallNotificationManager.CHANNEL_MISSED` is created in `ensureChannels`, while missed-call notification posting is left to system Telecom/CallLog instead of custom notification posts.
- **Hardcoded Operational Bounds & Environment Quirks:**
  - **Multi-Layer Force-Dark Opt-Out & Pure-White Call Surface Pinning:** Because OEM Android 10+ devices running system dark mode apply GPU RenderThread Force-Dark auto-inversion to light themes, `Theme.Phone`, `Theme.Phone.InCall`, `InCallActivity.window.decorView`, and `InCallScreen`'s `LocalView.current` explicitly disable `forceDarkAllowed`, and `InCallActivity` intentionally bypasses `theme_mode` / `dynamic_color_enabled` preferences in favor of `ThemeMode.LIGHT` (`dynamicColor = false`) to preserve a pure `#FFFFFF` surface across all call states.
  - `BlockedNumbersRepository` caps blocked audit log queries at `500` rows (`LIMIT 500`), uses a `4,000 ms` (`wasRecentlyBlocked`) deduplication window, and caps JSON imports at `5 MB` (`MAX_IMPORT_BYTES = 5 * 1024 * 1024`).
  - `CallLogRepository` caps system call log reads at `300` rows, local call log queries at `200` rows, and deduplicates blocked call logs within `3,000 ms`.
  - `CallManager` spaces queued IVR DTMF tones at `150 ms` tone + `65 ms` pause (`2,000 ms` for `,`), and caps `"Frequent"` contacts at top `8` and T9 dialpad matches at top `6` (top `3` rendered above the dialpad).
  - `PhoneInCallService` acquires `PROXIMITY_SCREEN_OFF_WAKE_LOCK` with a `4`-hour failsafe timeout (`4 * 60 * 60 * 1000L`) and auto-launches `InCallActivity` once per call phase (`lastAutoLaunchedKey`).
  - `IncomingCallSwipeBar` requires dragging `>= 75%` of half-track travel (`thresholdPx = maxTravelPx * 0.75f`) before answering or declining.
  - All JVM Android tests execute via Robolectric at `@Config(sdk = [34])` rather than SDK `36` (`targetSdk`), relying on Robolectric shadows for OS Telecom roles, providers, and SAF streams.
- **Active Source Code Technical Debt Markers:**
  - **Kotlin / Gradle / Shell source code:** None observed in source tree (`0` markers across `.kt`, `.kts`, and `.sh` files; the only template task marker exists on `app/src/main/res/xml/data_extraction_rules.xml:8`).
