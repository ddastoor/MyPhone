import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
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
  compileSdk = 36

  defaultConfig {
    applicationId = "com.myphone.dialer"
    minSdk = 29
    targetSdk = 36
    versionCode = appVersionCode
    versionName = appVersionName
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
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      val ksFile = rootProject.file("keystore/myphone-private.jks")
      if (ksFile.exists()) {
        signingConfig = signingConfigs.getByName("releasePrivate")
      }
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
        it.systemProperty(
          "roborazzi.test.record",
          (project.findProperty("roborazzi.test.record") ?: "false").toString(),
        )
        it.systemProperty(
          "roborazzi.test.verify",
          (project.findProperty("roborazzi.test.verify") ?: "true").toString(),
        )
      }
    }
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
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

  // Local unit & Robolectric tests
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.test.core)
  testImplementation(libs.androidx.test.ext.junit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)

  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}
