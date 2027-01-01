pluginManagement {
  repositories {
    gradlePluginPortal {
      content {
        excludeGroup("org.jetbrains.kotlin")
      }
    }
    google()
    maven { setUrl("https://maven-central.storage-download.googleapis.com/maven2/") }
    mavenCentral()
  }
}

include(
  ":core",
  ":app",
  ":branded",
  ":install_time_asset1",
  ":install_time_asset2",
  ":install_time_asset3",
  ":playstoremodule",
  ":standalonemodule",
  ":benchmark"
)
rootProject.name = "kiwix-android"
