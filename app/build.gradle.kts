plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
}

// Optional release signing, provided through environment variables (e.g. GitHub Actions secrets).
// The keystore itself is never committed; when all four variables are set, release builds are
// signed with that keystore. CI decodes the keystore secret to a file in RUNNER_TEMP and points
// MEDIA_WIDGET_KEYSTORE_FILE at it.
val releaseSigningEnv = mapOf(
  "MEDIA_WIDGET_KEYSTORE_FILE" to providers.environmentVariable("MEDIA_WIDGET_KEYSTORE_FILE").orNull?.takeIf(String::isNotBlank),
  "MEDIA_WIDGET_KEYSTORE_PASSWORD" to providers.environmentVariable("MEDIA_WIDGET_KEYSTORE_PASSWORD").orNull?.takeIf(String::isNotBlank),
  "MEDIA_WIDGET_KEY_ALIAS" to providers.environmentVariable("MEDIA_WIDGET_KEY_ALIAS").orNull?.takeIf(String::isNotBlank),
  "MEDIA_WIDGET_KEY_PASSWORD" to providers.environmentVariable("MEDIA_WIDGET_KEY_PASSWORD").orNull?.takeIf(String::isNotBlank),
)
val configuredReleaseSigning = releaseSigningEnv.values.filterNotNull()
if (configuredReleaseSigning.isNotEmpty() && configuredReleaseSigning.size != releaseSigningEnv.size) {
  val missing = releaseSigningEnv.filterValues { it == null }.keys
  throw GradleException("Incomplete release signing configuration; missing or empty: ${missing.joinToString()}")
}
val hasReleaseSigning = configuredReleaseSigning.size == releaseSigningEnv.size

android {
  namespace = "com.mediawidget.app"
  compileSdk = 37
  buildToolsVersion = "37.0.0"
  defaultConfig {
    applicationId = "com.mediawidget.app"
    minSdk = 24
    targetSdk = 37
    versionCode = 3
    versionName = "1.2"
  }

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = file(releaseSigningEnv.getValue("MEDIA_WIDGET_KEYSTORE_FILE")!!)
        storePassword = releaseSigningEnv.getValue("MEDIA_WIDGET_KEYSTORE_PASSWORD")
        keyAlias = releaseSigningEnv.getValue("MEDIA_WIDGET_KEY_ALIAS")
        keyPassword = releaseSigningEnv.getValue("MEDIA_WIDGET_KEY_PASSWORD")
      }
    }
  }

  buildTypes {
    debug {
      // Side-by-side bake-off identity: debug builds install as com.mediawidget.app.ds so they can
      // coexist with the other candidate. Release keeps com.mediawidget.app. Debug-only; drop
      // this suffix (and app/src/debug/res) when shipping the winner.
      applicationIdSuffix = ".ds"
    }
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (hasReleaseSigning) {
        signingConfig = signingConfigs.getByName("release")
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
    buildConfig = false
    shaders = false
  }

  dependenciesInfo {
    // Don't embed Play's dependency-metadata signing block; F-Droid's scanner rejects it.
    includeInApk = false
    includeInBundle = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
    jniLibs {
      // Keep the prebuilt AndroidX libraries untouched so builds on machines with
      // an NDK installed (such as F-Droid's buildserver) match builds without one.
      keepDebugSymbols += "**/*.so"
    }
  }
}

kotlin {
  compilerOptions {
    // Compile with the JVM Gradle runs on (JDK 17+; F-Droid's buildserver has
    // JDK 21) while keeping Java/bytecode compatibility at 17. This avoids
    // requiring a separately provisioned JDK 17 toolchain.
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
  }
}

// Baseline-profile outputs are known to vary between build environments; skip them so
// release APKs stay byte-reproducible across upstream CI and F-Droid's buildserver.
tasks.whenTaskAdded {
  if (name.contains("ArtProfile")) {
    enabled = false
  }
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Compose (app shell)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  debugImplementation(libs.androidx.compose.ui.tooling)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: JUnit
  testImplementation(libs.junit)

  // Instrumented tests: JUnit rules and runners
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}
