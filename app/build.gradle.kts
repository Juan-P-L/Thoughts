import com.android.build.api.instrumentation.InstrumentationScope
import com.thoughts.buildlogic.MediaPipeLoggerVisitor
import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import org.objectweb.asm.ClassVisitor
import com.android.build.api.variant.HasHostTestsBuilder
import com.android.build.api.variant.HostTestBuilder

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.ksp)
  alias(libs.plugins.hilt)
  alias(libs.plugins.legacy.kapt)
  alias(libs.plugins.objectbox)
}

android {
  namespace = "com.thoughts.app"
  compileSdk = 37
  defaultConfig {
    applicationId = "com.thoughts.app"
    minSdk = 29
    targetSdk = 37
    versionCode = 1
    versionName = "0.1.0"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }

  testOptions {
    // Compose Preview (used by the screenshot test suite) resolves layout XML and theme attributes.
    unitTests.isIncludeAndroidResources = true
    screenshotTests.create("screenshotTest") {
      engineVersion = libs.versions.screenshot.get()
      targetVariants.add("debug")
      dependencies {
        implementation(libs.androidx.compose.ui.tooling)
        implementation(libs.compose.screenshot.validation.api)
      }
    }
  }
}

kotlin {
  // LiteRT-LM 0.19.1 ships Java 21 bytecode, so kapt stub generation needs a 21 toolchain.
  jvmToolchain(21)
}

// MediaPipe pulls the datatransport telemetry chain. The CCT backend is the only network-capable
// upload component, so it is removed while transport-runtime stays available for MediaPipe to link.
// Do not exclude the whole group unless a build/link failure forces it; record that deviation.
configurations.configureEach {
  exclude(group = "com.google.android.datatransport", module = "transport-backend-cct")
}

// Compose Preview, which backs the screenshot test suite, needs Android resources packaged into a
// test APK for every variant it registers a preview task for. Release unit tests are otherwise
// disabled by default, so enable them here. AGP 9 hides the old `enableUnitTest` property; the
// supported replacement is the host-task builder entry.
androidComponents {
  // All app variants must avoid initializing the excluded telemetry upload backend.
  onVariants(selector().all()) { variant ->
    variant.instrumentation.transformClassesWith(
      MediaPipeLoggerTransform::class.java,
      InstrumentationScope.ALL,
    ) {}
  }
  beforeVariants(selector().withBuildType("release")) { variantBuilder ->
    val hostTests = (variantBuilder as HasHostTestsBuilder).hostTests
    hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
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

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation 3
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  // Dependency injection
  implementation(libs.hilt.android)
  ksp(libs.hilt.compiler)

  // Persistence and background work
  implementation(libs.objectbox.android)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.androidx.datastore.preferences)

  // Serialization
  implementation(libs.kotlinx.serialization.json)

  // On-device AI runtimes (no engine code yet; packs are downloaded in a later feature)
  implementation(libs.litertlm.android)
  implementation(libs.mediapipe.tasks.text)
}


// The factory compiles against this project's AGP plugin classpath. The pinned ASM visitor remains
// build-only Java in buildSrc, avoiding a second AGP/Kotlin plugin graph in the parent classloader.
abstract class MediaPipeLoggerTransform : AsmClassVisitorFactory<InstrumentationParameters.None> {
  override fun isInstrumentable(classData: ClassData): Boolean =
    classData.className == MediaPipeLoggerVisitor.FACTORY

  override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
    MediaPipeLoggerVisitor(nextClassVisitor)
}
