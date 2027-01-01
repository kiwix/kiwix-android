import branded.ApkCollector
import branded.BrandedApp
import branded.BrandedApps
import branded.createPublisher
import branded.transactionWithCommit
import com.android.build.api.dsl.ApplicationProductFlavor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import plugin.KiwixConfigurationPlugin
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.net.URI
import java.net.URLDecoder
import java.util.Base64
import java.util.Locale
import java.util.Locale.getDefault
import java.util.concurrent.TimeUnit

plugins {
  android
}

plugins.apply(KiwixConfigurationPlugin::class)

android {
  defaultConfig {
    applicationId = "org.kiwix"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  flavorDimensions += "default"
  productFlavors.apply {
    val brandedApps = BrandedApps.createDynamically(project.file("src"), this)
    all {
      val brandedApp = brandedApps.getValue(name)
      // Added namespace for every branded app to make it compatible with gradle 8.0 and above.
      // This is now specified in the Gradle configuration instead of declaring
      // it directly in the AndroidManifest file.
      namespace = "org.kiwix.kiwixmobile.custom"
      File("$projectDir/src", "$name/$name.zim").let {
        createDownloadTask(it, brandedApp)
        createPublishApkWithExpansionTask(it)
      }
      // Each entry is a separate install-time asset-pack module. Google Play caps every
      // individual asset pack at 1.5GB, so a ZIM larger than that must be spread across
      // multiple packs rather than multiple files within a single pack.
      val installTimeAssetModuleDirs = listOf(
        File("$projectDir/../install_time_asset1/src/main/assets"),
        File("$projectDir/../install_time_asset2/src/main/assets"),
        File("$projectDir/../install_time_asset3/src/main/assets")
      )
      createDownloadTaskForPlayAssetDelivery(installTimeAssetModuleDirs, brandedApp)
      createPublishBundleWithAssetPlayDelivery()
    }
  }

  bundle {
    language {
      // This is for testing the bundle file for the play store
      // Context: #3503
      enableSplit = false
    }
  }
  assetPacks += ":install_time_asset1"
  assetPacks += ":install_time_asset2"
  assetPacks += ":install_time_asset3"
  androidResources {
    // to not compress zim file in asset folder
    noCompress.add("zim")
  }
}

val apkCollector = ApkCollector()

// The new way for getting the APKs info.
androidComponents {
  onVariants { variant ->
    apkCollector.register(variant)
  }
}

dependencies {
  // Branded apps are released on playStore, so they get :playstoremodule (ObjectBox migration,
  // in-app review, and any future GMS-dependent feature) rather than :standalonemodule.
  implementation(project(":playstoremodule"))
}

fun ApplicationProductFlavor.createDownloadTask(
  file: File,
  brandedApp: BrandedApp
): TaskProvider<Task> =
  tasks.register(
    "download${
      name.replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else "$it"
      }
    }Zim"
  ) {
    description =
      "Downloads the ZIM file for the $name branded app and saves it to the specified file location."
    group = "Downloading"
    doLast {
      if (!file.exists()) {
        file.createNewFile()

        zimDownloadHttpClient().newCall(fetchRequest(brandedApp.url)).execute().use { response ->
          if (response.isSuccessful) {
            response.body?.let { responseBody ->
              writeZimFileData(responseBody, file)
            }
          } else {
            throw RuntimeException(
              "Download Failed. Error: ${response.message}\n" +
                " Status Code: ${response.code}"
            )
          }
        }
      }
    }
  }

fun zimDownloadHttpClient(): OkHttpClient =
  OkHttpClient.Builder()
    .connectTimeout(30, TimeUnit.SECONDS)
    .readTimeout(5, TimeUnit.MINUTES)
    .writeTimeout(5, TimeUnit.MINUTES)
    .build()

fun fetchRequest(urlString: String): Request {
  val url = urlString.replace("\"", "")
  return if (url.isAuthenticationUrl) {
    Request
      .Builder()
      .url(URI.create(url.removeAuthenticationFromUrl).toURL())
      .header(
        "Authorization",
        "Basic " +
          Base64.getEncoder().encodeToString(System.getenv(url.secretKey).toByteArray())
      ).build()
  } else {
    Request
      .Builder()
      .url(URI.create(url).toURL())
      .build()
  }
}

fun writeZimFileData(responseBody: ResponseBody, file: File) {
  FileOutputStream(file).use { outputStream ->
    responseBody.byteStream().use { inputStream ->
      val buffer = ByteArray(4096)
      var bytesRead: Int
      while (inputStream.read(buffer).also { bytesRead = it } != -1) {
        outputStream.write(buffer, 0, bytesRead)
      }
      outputStream.flush()
    }
  }
}

fun splitZimIntoModulesWithZimsplit(
  zimFile: File,
  outputDir: File,
  moduleDirs: List<File>,
  targetPartSize: Long = 1_448_000_000,
  // Play's per-asset-pack cap is 1.5GB (decimal, 1_500_000_000 bytes). Leave only ~2MB
  // headroom for pack manifest/signature overhead so every module uses as much of the
  // budget as possible.
  moduleCapacity: Long = 1_498_000_000,
  maxTotalZimSize: Long = 3_800_000_000
) {
  check(zimFile.length() <= maxTotalZimSize) {
    "ZIM file (${zimFile.length()} bytes) exceeds the $maxTotalZimSize-byte budget reserved " +
      "for it under Play's 4GB cumulative base+install-time-asset-packs limit. Shrink the " +
      "ZIM, or if the base app's own size has headroom to spare, raise maxTotalZimSize " +
      "(but keep base app size + maxTotalZimSize under 4,000,000,000)."
  }

  if (zimFile.length() <= targetPartSize) {
    check(zimFile.length() <= moduleCapacity) {
      "ZIM file (${zimFile.length()} bytes) exceeds the $moduleCapacity-byte per-module " +
        "capacity even though it's under targetPartSize; lower targetPartSize below " +
        "moduleCapacity."
    }
    zimFile.copyTo(File(moduleDirs.first(), "chunk1.zim"), overwrite = true)
    return
  }

  val partsPrefix = File(outputDir, "part.zim")
  val process = ProcessBuilder(
    "zimsplit",
    "--prefix=${partsPrefix.absolutePath}",
    "--size=$targetPartSize",
    zimFile.absolutePath
  ).redirectErrorStream(true).start()
  val output = process.inputStream.bufferedReader().readText()
  val exitCode = process.waitFor()
  check(exitCode == 0) { "zimsplit failed (exit $exitCode):\n$output" }

  val parts = outputDir.listFiles { candidate -> candidate.name.startsWith("part.zim") }
    ?.sortedBy { it.name }
    .orEmpty()
  check(parts.isNotEmpty()) { "zimsplit produced no output parts:\n$output" }

  var moduleIndex = 0
  var bytesInCurrentModule = 0L
  var chunkNumber = 0

  parts.forEach { part ->
    check(part.length() <= moduleCapacity) {
      "zimsplit produced a part (${part.name}, ${part.length()} bytes) that alone exceeds " +
        "the $moduleCapacity-byte per-module capacity. Lower targetPartSize and retry."
    }
    if (bytesInCurrentModule + part.length() > moduleCapacity) {
      moduleIndex++
      bytesInCurrentModule = 0
      check(moduleIndex < moduleDirs.size) {
        "ZIM file is too large for the ${moduleDirs.size} pre-declared install-time " +
          "asset-pack modules. Declare another install_time_assetN module and add its " +
          "assets directory to moduleDirs."
      }
    }
    chunkNumber++
    part.copyTo(File(moduleDirs[moduleIndex], "chunk$chunkNumber.zim"), overwrite = true)
    bytesInCurrentModule += part.length()
  }
}

fun ApplicationProductFlavor.createDownloadTaskForPlayAssetDelivery(
  moduleDirs: List<File>,
  brandedApp: BrandedApp
): TaskProvider<Task> {
  val brandName = name
  return tasks.register(
    "download${
      brandName.replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else "$it"
      }
    }ZimAndPutInAssetFolder"
  ) {
    description =
      "Downloads the ZIM file for the $brandName branded app, splits it with zimsplit, " +
      "and distributes the parts into the install-time asset-pack modules for Play Asset " +
      "Delivery."
    group = "Downloading"
    doLast {
      moduleDirs.forEach { moduleDir ->
        moduleDir.listFiles { candidate ->
          candidate.name.startsWith("chunk") && candidate.name.endsWith(".zim")
        }?.forEach { it.delete() }
      }

      // Scratch space for the whole downloaded ZIM and zimsplit's raw output, outside any
      // module's assets folder so neither ends up bundled; cleared before and after the run.
      val scratchDir = File(layout.buildDirectory.get().asFile, "tmp/zimSplit/$brandName")
      scratchDir.deleteRecursively()
      scratchDir.mkdirs()
      val downloadedZimFile = File(scratchDir, "$brandName.zim")

      zimDownloadHttpClient().newCall(fetchRequest(brandedApp.url)).execute().use { response ->
        if (response.isSuccessful) {
          response.body?.let { responseBody ->
            writeZimFileData(responseBody, downloadedZimFile)
          }
        } else {
          throw RuntimeException(
            "Download Failed. Error: ${response.message}\n" +
              " Status Code: ${response.code}"
          )
        }
      }

      splitZimIntoModulesWithZimsplit(downloadedZimFile, scratchDir, moduleDirs)
      scratchDir.deleteRecursively()
    }
  }
}

val String.decodeUrl: String
  get() = URLDecoder.decode(this, "UTF-8")
val String.isAuthenticationUrl: Boolean
  get() = decodeUrl.trim().matches(Regex("https://[^@]+@.*\\.zim"))

val String.secretKey: String
  get() =
    decodeUrl
      .substringAfter("{{", "")
      .substringBefore("}}", "")
      .trim()

val String.removeAuthenticationFromUrl: String
  get() =
    decodeUrl
      .trim()
      .replace(Regex("\\{\\{\\s*[^}]+\\s*\\}\\}@"), "")

fun ApplicationProductFlavor.createPublishApkWithExpansionTask(file: File): TaskProvider<Task> {
  val capitalizedName =
    name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else "$it" }
  return tasks.register("publish${capitalizedName}ReleaseApkWithExpansionFile") {
    group = "publishing"
    description = "Uploads $capitalizedName to the Play Console with an Expansion file"
    doLast {
      val packageName = "org.kiwix$applicationIdSuffix"
      println("packageName $packageName")
      createPublisher(File(rootDir, "playstore.json"))
        .transactionWithCommit(packageName) {
          val apks = apkCollector.findReleaseApks(capitalizedName.lowercase(getDefault()))
          apks.forEach(::uploadApk)
          uploadExpansionTo(file, apks.first().versionCode)
          apks.drop(1).forEach { attachExpansionTo(apks.first().versionCode, it) }
          addToTrack(apks)
        }
    }
  }
}

fun ApplicationProductFlavor.createPublishBundleWithAssetPlayDelivery(): TaskProvider<Task> {
  val capitalizedName =
    name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else "$it" }
  return tasks.register("publish${capitalizedName}ReleaseBundleWithPlayAssetDelivery") {
    group = "publishing"
    description = "Uploads $capitalizedName to the Play Console with an Play Asset delivery mode"
    doLast {
      val packageName = "org.kiwix$applicationIdSuffix"
      println("packageName $packageName")
      createPublisher(File(rootDir, "playstore.json"))
        .transactionWithCommit(packageName) {
          val generatedBundleFile =
            File(
              "${layout.buildDirectory.get()}/outputs/bundle/${capitalizedName.lowercase(Locale.getDefault())}" +
                "Release/branded-${capitalizedName.lowercase(Locale.getDefault())}-release.aab"
            )
          if (generatedBundleFile.exists()) {
            uploadBundle(generatedBundleFile)
            addBundleToTrack("7$versionCode".toInt(), versionName)
          } else {
            throw FileNotFoundException("Unable to find generated aab file")
          }
        }
    }
  }
}

afterEvaluate {
  tasks.filter { it.name.contains("ReleaseApkWithExpansionFile") }.forEach {
    val flavorName =
      it.name.substringAfter("publish").substringBefore("ReleaseApkWithExpansionFile")
    it.dependsOn.add(tasks.getByName("download${flavorName}Zim"))
    it.dependsOn.add(tasks.getByName("assemble${flavorName}Release"))
  }
  tasks
    .filter { it.name.contains("ReleaseBundleWithPlayAssetDelivery") }
    .forEach { releaseBundleWithPlayAssetDeliveryTask ->
      val flavorName =
        releaseBundleWithPlayAssetDeliveryTask
          .name
          .substringAfter("publish")
          .substringBefore("ReleaseBundleWithPlayAssetDelivery")
      val downloadAndPutAssetTask = tasks.getByName("download${flavorName}ZimAndPutInAssetFolder")
      val bundleReleaseTask = tasks.getByName("bundle${flavorName}Release")
      releaseBundleWithPlayAssetDeliveryTask.dependsOn(bundleReleaseTask)
      bundleReleaseTask.dependsOn(downloadAndPutAssetTask)
    }
}
