# MyPhone Testing Strategy

MyPhone (`com.myphone.dialer`) uses a layered, offline-first Android testing pyramid built on **JUnit 4**, **Robolectric 4.16.1**, **Compose UI Testing**, **Roborazzi 1.81.0**, **JaCoCo 0.8.13**, **AndroidX Instrumented Tests**, and **Maestro** headless E2E flows.

## Test Layers

| Layer | Location | Framework | Purpose |
| :--- | :--- | :--- | :--- |
| **Unit & Domain Tests** | `app/src/test/.../domain/`, `data/`, `telecom/` | JUnit 4 + `kotlinx-coroutines-test` + Robolectric | Fast pure-logic, repository, SQLite, Telecom, and CallScreening verification |
| **Compose UI Behavior Tests** | `app/src/test/.../ui/` | `androidx.compose.ui:ui-test-junit4` + Robolectric | Screen behavior, dialogs, accessibility/font-scale (`1.5x`), and responsive widths (`DeviceConfigurationOverride`) |
| **Visual Screenshot Tests** | `app/src/test/.../ui/VisualRegressionScreenshotTest.kt` | Roborazzi `1.81.0` (`@GraphicsMode(NATIVE)`) | Golden `.png` verification in `app/src/test/screenshots/` across Light/Dark, `360×640`, `384×854` (`1.3x`), and `411×914` |
| **Code Coverage** | `app/build/reports/jacoco/jacocoTestDebugUnitTestReport/` | JaCoCo `0.8.13` | Line & branch coverage (HTML + XML) for `:app` unit & Robolectric suites |
| **Instrumented SQLite Tests** | `app/src/androidTest/.../data/db/AppDatabaseInstrumentedTest.kt` | AndroidJUnit4 (`AndroidJUnitRunner`) | Verifies `AppDatabaseHelper` schema creation, v5→v6 migration, and constraints on the real Android SQLite engine |
| **End-to-End (E2E) Flows** | `.maestro/*.yaml` + `scripts/run-e2e-regression.sh` | Maestro + headless KVM emulator (`agent_phone`) | Full APK install, role/permissions, live GSM call simulation (`adb emu`), `dumpsys`, and crash checks |

## Commands

```bash
# Run a targeted JVM / Robolectric test class (fast default during development)
./gradlew :app:testDebugUnitTest --tests "com.myphone.dialer.ui.ResponsiveLayoutCoverageTest"

# Run the full local JVM, Compose UI, and Roborazzi screenshot suite
./gradlew :app:testDebugUnitTest

# Generate JaCoCo HTML & XML code coverage reports
./gradlew :app:jacocoTestDebugUnitTestReport
# HTML report: app/build/reports/jacoco/jacocoTestDebugUnitTestReport/html/index.html
# XML report:  app/build/reports/jacoco/jacocoTestDebugUnitTestReport/jacocoTestDebugUnitTestReport.xml

# Re-record Roborazzi golden screenshots after intentional UI updates
./gradlew :app:testDebugUnitTest --tests "*.VisualRegressionScreenshotTest" \
  -Proborazzi.test.record=true -Proborazzi.test.verify=false

# Build instrumented androidTest APK (and run on a connected device/emulator)
./gradlew :app:assembleDebugAndroidTest
./gradlew :app:connectedDebugAndroidTest

# Run the unattended headless KVM emulator E2E regression suite (discretionary for high-risk changes)
./scripts/run-e2e-regression.sh
```

## Golden Screenshot Baselines

Reference `.png` files live in `app/src/test/screenshots/` and are committed to Git so layout regressions across compact (`360×640`), OEM (`384×854` at `1.3x` font scale), and tall (`411×914`) viewports are caught automatically during `testDebugUnitTest`.
