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
        File("$projectDir/../install_time_asset/src/main/assets"),
        File("$projectDir/../install_time_asset2/src/main/assets"),
        File("$projectDir/../install_time_asset3/src/main/assets")
      )
      File(installTimeAssetModuleDirs.first(), "$name.zim").let {
        createDownloadTaskForPlayAssetDelivery(it, installTimeAssetModuleDirs, brandedApp)
        createPublishBundleWithAssetPlayDelivery()
      }
    }
  }

  bundle {
    language {
      // This is for testing the bundle file for the play store
      // Context: #3503
      enableSplit = false
    }
  }
  assetPacks += ":install_time_asset"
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

        OkHttpClient().newCall(fetchRequest(brandedApp.url)).execute().use { response ->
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

fun writeZimFileDataInChunk(
  responseBody: ResponseBody,
  moduleDirs: List<File>,
  // create a chunk of 500MB
  chunkSize: Long = 500 * 1024 * 1024,
  // Play's per-asset-pack cap is 1.5GB (decimal, 1_500_000_000 bytes). Target 1.49GB so
  // every module uses nearly the full budget while leaving ~10MB headroom for pack
  // manifest/signature overhead.
  moduleCapacity: Long = 1_490_000_000
) {
  var outputStream: FileOutputStream? = null
  val buffer = ByteArray(4096)
  var bytesRead: Int
  var totalBytesWrittenToChunk = 0L
  var totalBytesWrittenToModule = 0L
  var chunkNumber = 0
  var moduleIndex = 0

  responseBody.byteStream().use { inputStream ->
    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
      // Track fullness per write (buffer-sized, not chunk-sized): reserving a whole
      // chunkSize of headroom before switching modules would leave each module only
      // ~(moduleCapacity - chunkSize) full, wasting capacity and forcing extra modules.
      // Checking at buffer granularity lets the last chunk in a module be a partial
      // chunk that fills it almost exactly, at the cost of at most one buffer (4KB)
      // of imprecision in either direction.
      val moduleIsFull = outputStream != null && totalBytesWrittenToModule >= moduleCapacity
      val chunkIsFull = outputStream == null || totalBytesWrittenToChunk >= chunkSize
      if (moduleIsFull) {
        moduleIndex++
        totalBytesWrittenToModule = 0
        check(moduleIndex < moduleDirs.size) {
          "ZIM file is too large for the ${moduleDirs.size} pre-declared install-time " +
            "asset-pack modules. Declare another install_time_assetN module and add its " +
            "assets directory to moduleDirs."
        }
      }
      if (moduleIsFull || chunkIsFull) {
        // Close the current chunk and open a new one
        outputStream?.flush()
        outputStream?.close()
        chunkNumber++
        val nextChunkFile = File(moduleDirs[moduleIndex], "chunk$chunkNumber.zim")
        nextChunkFile.createNewFile()
        outputStream = FileOutputStream(nextChunkFile)
        totalBytesWrittenToChunk = 0 // Reset totalBytesWrittenToChunk for the new chunk
      }

      // Write data to the output stream
      outputStream?.write(buffer, 0, bytesRead)
      totalBytesWrittenToChunk += bytesRead
      totalBytesWrittenToModule += bytesRead
    }
  }

  // Close the last chunk (if any)
  outputStream?.flush()
  outputStream?.close()
}

fun ApplicationProductFlavor.createDownloadTaskForPlayAssetDelivery(
  file: File,
  moduleDirs: List<File>,
  brandedApp: BrandedApp
): TaskProvider<Task> =
  tasks.register(
    "download${
      name.replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else "$it"
      }
    }ZimAndPutInAssetFolder"
  ) {
    description =
      "Downloads the ZIM file for the $name branded app and saves it to the specified file location in the asset folder for Play Asset Delivery."
    group = "Downloading"
    doLast {
      if (file.exists()) file.delete()
      file.createNewFile()
      moduleDirs.forEach { moduleDir ->
        moduleDir.listFiles { candidate ->
          candidate.name.startsWith("chunk") && candidate.name.endsWith(".zim")
        }?.forEach { it.delete() }
      }

      OkHttpClient().newCall(fetchRequest(brandedApp.url)).execute().use { response ->
        if (response.isSuccessful) {
          response.body?.let { responseBody ->
            writeZimFileDataInChunk(responseBody, moduleDirs)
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
