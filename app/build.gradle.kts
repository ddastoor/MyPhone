import java.util.Properties
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.detekt)
  id("jacoco")
}

detekt {
  buildUponDefaultConfig = true
  allRules = false
  config.setFrom(rootProject.file("config/detekt/detekt.yml"))
  source.setFrom("src/main/kotlin")
  parallel = true
}

jacoco {
  toolVersion = "0.8.16"
}

val versionProps = Properties().apply {
  val file = rootProject.file("version.properties")
  if (file.exists()) {
    file.inputStream().use { load(it) }
  }
}
val appVersionName = (project.findProperty("versionName") as String?)
  ?: versionProps.getProperty("VERSION_NAME", "1.0.0")
val appVersionCode = ((project.findProperty("versionCode") as String?)
  ?: versionProps.getProperty("VERSION_CODE", "1")).toInt()

android {
  namespace = "com.myphone.dialer"
  compileSdk {
    version = release(37) {
      minorApiLevel = 2
    }
  }

  defaultConfig {
    applicationId = "com.myphone.dialer"
    minSdk = 29
    targetSdk = 36
    versionCode = appVersionCode
    versionName = appVersionName
    buildConfigField("String", "GITHUB_REPO_URL", "\"https://github.com/ddastoor/MyPhone\"")
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    create("releasePrivate") {
      val ksFile = rootProject.file("keystore/myphone-private.jks")
      if (ksFile.exists()) {
        storeFile = ksFile
        storePassword = System.getenv("MYPHONE_KEYSTORE_PASS") ?: "myphone-private-pass"
        keyAlias = "myphone"
        keyPassword = System.getenv("MYPHONE_KEY_PASS") ?: "myphone-private-pass"
        enableV1Signing = true
        enableV2Signing = true
        enableV3Signing = true
      }
    }
  }

  buildTypes {
    debug {
      buildConfigField("boolean", "STRICT_MODE_LOGGING", "true")
    }
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      buildConfigField("boolean", "STRICT_MODE_LOGGING", "false")
      val ksFile = rootProject.file("keystore/myphone-private.jks")
      if (ksFile.exists()) {
        signingConfig = signingConfigs.getByName("releasePrivate")
      }
    }
    // The release build (R8-optimized, same code users run) signed with the debug key, for the
    // emulator E2E suite. It also logs StrictMode violations so the suite can report main-thread
    // disk access.
    create("e2e") {
      initWith(getByName("release"))
      signingConfig = signingConfigs.getByName("debug")
      matchingFallbacks += listOf("release")
      buildConfigField("boolean", "STRICT_MODE_LOGGING", "true")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      isReturnDefaultValues = true
      all {
        it.maxHeapSize = "2048m"
        // Same results on every machine: dates, times and number formats in screenshots and
        // assertions don't depend on where the tests run.
        it.systemProperty("user.timezone", "UTC")
        it.systemProperty("user.language", "en")
        it.systemProperty("user.country", "US")
        it.systemProperty(
          "roborazzi.test.record",
          (project.findProperty("roborazzi.test.record") ?: "false").toString(),
        )
        it.systemProperty(
          "roborazzi.test.verify",
          (project.findProperty("roborazzi.test.verify") ?: "true").toString(),
        )
        it.extensions.configure(JacocoTaskExtension::class.java) {
          isIncludeNoLocationClasses = true
          excludes = listOf("jdk.internal.*")
        }
      }
    }
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }

  lint {
    abortOnError = true
    checkReleaseBuilds = true
    warningsAsErrors = false
    htmlReport = true
    xmlReport = true
    fatal += setOf(
      "MissingPermission",
      "NewApi",
      "ExportedReceiver",
      "ExportedService",
      "MutableImplicitPendingIntent",
      "StartActivityAndCollapseDeprecated",
      "RestrictedApi",
    )
    // Pure style/opinionated checks and default-dialer voicemail permissions
    disable += setOf(
      "ProtectedPermissions",
      "ComposeModifierMissing",
      "ComposeParameterOrder",
      "ComposeModifierComposed",
      "ContextCastToActivity",
    )
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)
  testImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.kotlinx.serialization.json)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  debugImplementation(libs.androidx.compose.ui.tooling)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  // Compose Lint (compile/lint-time Compose bug & recomposition checks)
  lintChecks(libs.compose.lint.checks)

  // Debug-only runtime leak detection (zero bytes in Release APK)
  debugImplementation(libs.leakcanary.android)

  // Local unit & Robolectric tests
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.turbine)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.test.core)
  testImplementation(libs.androidx.test.ext.junit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)

  // Instrumented tests (real Android SQLite & UI Automator system-UI tests)
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
  androidTestImplementation(libs.androidx.test.uiautomator)
}

tasks.register<JacocoReport>("jacocoTestDebugUnitTestReport") {
  group = "verification"
  description = "Generates XML and HTML JaCoCo code coverage reports for Debug unit tests."
  dependsOn("testDebugUnitTest")

  reports {
    xml.required.set(true)
    html.required.set(true)
    csv.required.set(false)
  }

  val fileFilter = listOf(
    "**/R.class",
    "**/R$*.class",
    "**/BuildConfig.*",
    "**/Manifest*.*",
    "**/*Test*.*",
    "android/**/*.*",
    "**/ComposableSingletons$*.class",
  )

  val buildDirFile = layout.buildDirectory.asFile.get()
  val kotlinClasses = fileTree("$buildDirFile/tmp/kotlin-classes/debug") {
    exclude(fileFilter)
  }
  val compiledClasses = fileTree("$buildDirFile/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes") {
    exclude(fileFilter)
  }
  val javaClasses = fileTree("$buildDirFile/intermediates/javac/debug/compileDebugJavaWithJavac/classes") {
    exclude(fileFilter)
  }

  classDirectories.setFrom(files(kotlinClasses, compiledClasses, javaClasses))
  sourceDirectories.setFrom(files("src/main/kotlin", "src/main/java"))
  executionData.setFrom(
    fileTree(buildDirFile) {
      include(
        "jacoco/testDebugUnitTest.exec",
        "outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec",
      )
    }
  )
}
