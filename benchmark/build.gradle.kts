plugins {
  id("com.android.test")
}

android {
  namespace = "org.kiwix.kiwixmobile.benchmark"
  compileSdk = Config.COMPILE_SDK

  defaultConfig {
    minSdk = Config.MIN_SDK
    targetSdk = Config.TARGET_SDK

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR"
  }

  compileOptions.apply {
    encoding = "UTF-8"
    sourceCompatibility = Config.javaVersion
    targetCompatibility = Config.javaVersion
    isCoreLibraryDesugaringEnabled = true
  }

  buildTypes {
    create("benchmark") {
      isDebuggable = true
      signingConfig = getByName("debug").signingConfig
      matchingFallbacks += "release"
      proguardFile("benchmark-rules.pro")
    }
  }

  targetProjectPath = ":app"
  experimentalProperties["android.experimental.self-instrumenting"] = true
}

dependencies {
  add("coreLibraryDesugaring", Libs.DESUGAR_JDK_LIBS)
  implementation(Libs.junit)
  implementation(Libs.espresso_core)
  implementation(Libs.uiautomator)
  implementation(Libs.BENCHMARK_MACRO_JUNIT4)
  add("benchmarkImplementation", project(":playstoremodule"))
  add("coreLibraryDesugaring", Libs.DESUGAR_JDK_LIBS)
}

androidComponents {
  beforeVariants(selector().all()) {
    it.enable = it.buildType == "benchmark"
  }
}
