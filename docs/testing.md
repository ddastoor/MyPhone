# MyPhone Testing & Quality Strategy

MyPhone (`com.myphone.dialer`) uses a layered, offline-first Android testing and bug-prevention stack built on **Android Lint + Slack Compose Lint**, **Detekt**, **JUnit 4**, **Cash App Turbine**, **Seeded Property/Fuzz Testing**, **Robolectric 4.16.1**, **Compose UI Testing**, **Roborazzi 1.81.0**, **JaCoCo 0.8.13**, **Debug LeakCanary + StrictMode**, **AndroidX Instrumented SQLite + UI Automator**, **Maestro** headless E2E flows, and **GitHub Actions CI**.

## Quality & Test Layers

| Layer | Location | Framework / Tool | Purpose |
| :--- | :--- | :--- | :--- |
| **Static Analysis (Kotlin)** | `config/detekt/detekt.yml` | Detekt `1.23.8` | Bug-prevention rules (`potential-bugs`, `coroutines`, `exceptions`, `performance`, `empty-blocks`) with `maxIssues: 0` |
| **Android & Compose Lint** | `app/build.gradle.kts` (`lint {}`) | AGP Lint + Slack `compose-lint-checks` `1.4.2` | Fatal build gate for `MissingPermission`, `NewApi`, `Exported*`, `MutableImplicitPendingIntent`, `StartActivityAndCollapseDeprecated`, and `RestrictedApi` |
| **Unit & Domain Tests** | `app/src/test/.../domain/`, `data/`, `telecom/` | JUnit 4 + `kotlinx-coroutines-test` + Robolectric | Pure-logic, repository, SQLite, Telecom, and CallScreening verification |
| **Reactive Stream Tests** | `app/src/test/.../flow/` | Cash App Turbine `1.2.0` | Deterministic `StateFlow` emission & state-machine verification |
| **Parser Fuzz & Invariants** | `app/src/test/.../fuzz/ParserFuzzAndInvariantsTest.kt` | Deterministic seeded Kotlin fuzz harness | 1,000+ randomized & adversarial inputs + ReDoS guards across all 8 untrusted-input parsers |
| **Compose UI Behavior Tests** | `app/src/test/.../ui/` | `androidx.compose.ui:ui-test-junit4` + Robolectric | Screen behavior, dialogs, accessibility/font-scale (`1.5x`), and responsive widths (`DeviceConfigurationOverride`) |
| **Visual Screenshot Tests** | `app/src/test/.../ui/VisualRegressionScreenshotTest.kt` | Roborazzi `1.81.0` (`@GraphicsMode(NATIVE)`) | Golden `.png` verification in `app/src/test/screenshots/` across Light/Dark, `360×640`, `384×854` (`1.3x`), and `411×914` |
| **Code Coverage** | `app/build/reports/jacoco/jacocoTestDebugUnitTestReport/` | JaCoCo `0.8.13` | Line (`79.8%` overall; `94%–100%` on core DB/search/blocking/contacts), method, and branch coverage (HTML + XML) |
| **Debug Runtime Sentinels** | `MyPhoneApplication.kt` + `debugImplementation` | LeakCanary `2.14` + Android `StrictMode` | Debug-only leak, cursor, broadcast-receiver, and file-URI checks (0 bytes in Release APK) |
| **Instrumented Device Tests** | `app/src/androidTest/.../` | `AndroidJUnitRunner` + UI Automator `2.3.0` | Real Android SQLite v8 schema/migration verification (`AppDatabaseInstrumentedTest`) + System UI & notification shade resilience (`SystemUiAndDatabaseInstrumentedTest`) |
| **End-to-End (E2E) Flows** | `.maestro/*.yaml` + `scripts/run-e2e-regression.sh` | Maestro (11 flows) + headless KVM emulator (`agent_phone`); on GitHub `.github/workflows/ui-e2e.yml` runs a Pixel 7 (Android 14) and a 360×640 phone (Android 11, font 130%) | Full APK install, role/permissions, "Send to contact" share target, live GSM call simulation (`adb emu`), `dumpsys`, and crash checks. Each flow starts from a reset screen; a failed flow prints the screen, the crash buffer and the foreground app to the log, and the live call checks still run |
| **Continuous Integration** | `.github/workflows/ci.yml` | GitHub Actions | Runs `:app:detekt`, `:app:lintDebug`, `:app:jacocoTestDebugUnitTestReport`, and `:app:assembleDebugAndroidTest` on every push/PR |

## Commands

```bash
# Run Detekt static analysis + strict Android/Compose Lint checks
./gradlew :app:detekt :app:lintDebug

# Run a targeted JVM / Robolectric / Fuzz / Turbine test class (fast default during development)
./gradlew :app:testDebugUnitTest --tests "com.myphone.dialer.fuzz.ParserFuzzAndInvariantsTest"

# Run the full local JVM, Compose UI, Fuzz, Turbine, and Roborazzi screenshot suite (1042 tests)
./gradlew :app:testDebugUnitTest

# Generate JaCoCo HTML & XML code coverage reports
./gradlew :app:jacocoTestDebugUnitTestReport
# HTML report: app/build/reports/jacoco/jacocoTestDebugUnitTestReport/html/index.html
# XML report:  app/build/reports/jacoco/jacocoTestDebugUnitTestReport/jacocoTestDebugUnitTestReport.xml

# Re-record Roborazzi golden screenshots after intentional UI updates
./gradlew :app:testDebugUnitTest --tests "*.VisualRegressionScreenshotTest" \
  -Proborazzi.test.record=true -Proborazzi.test.verify=false

# Build & run instrumented SQLite v8 + UI Automator tests on the headless KVM emulator
./gradlew :app:assembleDebugAndroidTest
./scripts/android-headless-runner.sh -- ./gradlew :app:connectedDebugAndroidTest --no-daemon

# Run the unattended headless KVM emulator E2E regression suite (discretionary for high-risk changes)
./scripts/run-e2e-regression.sh
```

## Golden Screenshot Baselines

Reference `.png` files live in `app/src/test/screenshots/` and are committed to Git so layout regressions across compact (`360×640`), OEM (`384×854` at `1.3x` font scale), and tall (`411×914`) viewports are caught automatically during `testDebugUnitTest`.
