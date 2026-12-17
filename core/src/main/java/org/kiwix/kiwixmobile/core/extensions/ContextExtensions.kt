/*
 * Kiwix Android
 * Copyright (c) 2019 Kiwix <android.kiwix.org>
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 *
 */

package org.kiwix.kiwixmobile.core.extensions

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Context.RECEIVER_NOT_EXPORTED
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Resources
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.core.net.toUri
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.base.BaseBroadcastReceiver
import org.kiwix.kiwixmobile.core.utils.TAG_KIWIX
import org.kiwix.kiwixmobile.core.utils.files.Log
import java.util.Locale

private var activeToast: Toast? = null

fun Context?.toast(
  stringId: Int,
  length: Int = Toast.LENGTH_LONG
) {
  this?.let {
    activeToast?.cancel()
    activeToast = Toast.makeText(this.applicationContext, stringId, length).apply {
      show()
    }
  }
}

fun Context?.toast(
  text: String,
  length: Int = Toast.LENGTH_LONG
) {
  this?.let {
    activeToast?.cancel()
    activeToast = Toast.makeText(this.applicationContext, text, length).apply {
      show()
    }
  }
}

fun Context.registerReceiver(baseBroadcastReceiver: BaseBroadcastReceiver): Intent? =
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    registerReceiver(
      baseBroadcastReceiver,
      IntentFilter(baseBroadcastReceiver.action),
      RECEIVER_NOT_EXPORTED
    )
  } else {
    registerReceiver(
      baseBroadcastReceiver,
      IntentFilter(baseBroadcastReceiver.action)
    )
  }

val Context.locale: Locale
  get() = resources.configuration.locales.get(0)

@RequiresApi(Build.VERSION_CODES.R)
fun Context.navigateToSettings() {
  val intent =
    Intent().apply {
      action = Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
      data = Uri.fromParts("package", packageName, null)
    }
  if (!startActivityWithContext(intent)) {
    // Fallback to the general All Files Access settings list
    startActivityWithContext(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
  }
}

fun Context.navigateToAppSettings(targetPackageName: String = packageName) {
  startActivityWithContext(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.fromParts("package", targetPackageName, null)
    }
  )
}

/**
 * Opens the Play Store listing for [targetPackageName], falling back to the browser
 * when no Play Store app is installed to handle the `market://` scheme.
 */
fun Context.navigateToPlayStore(targetPackageName: String) {
  val marketUri = "market://details?id=$targetPackageName".toUri()
  val playStoreUri =
    "https://play.google.com/store/apps/details?id=$targetPackageName".toUri()
  val goToMarket = Intent(Intent.ACTION_VIEW, marketUri)
  if (!startActivityWithContext(goToMarket)) {
    startActivityWithContext(
      Intent(Intent.ACTION_VIEW, playStoreUri),
      R.string.no_play_store_application_installed
    )
  }
}

/**
 * Starts [intent] from any [Context], and reports whether the activity was actually started.
 *
 * Adds [Intent.FLAG_ACTIVITY_NEW_TASK] when no `Activity` backs the context, e.g. the
 * `Application` injected into ViewModels, where `startActivity()` would otherwise throw. Launches
 * refused by the system are logged instead of crashing: an activity that is not exported fails
 * with a `SecurityException`, and one that disappears after being resolved fails with an
 * [ActivityNotFoundException]
 *
 * @param errorMessageRes Message to show when nothing could handle [intent], or `null` for none.
 * @return `true` when the activity was started, so callers can fall back to another intent.
 */
fun Context.startActivityWithContext(
  intent: Intent,
  @StringRes errorMessageRes: Int? = null
): Boolean {
  if (findActivity() == null) {
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  return try {
    startActivity(intent)
    true
  } catch (activityNotFoundException: ActivityNotFoundException) {
    onStartActivityFailed(intent, errorMessageRes, activityNotFoundException)
  } catch (notExportedException: SecurityException) {
    onStartActivityFailed(intent, errorMessageRes, notExportedException)
  }
}

private fun Context.onStartActivityFailed(
  intent: Intent,
  @StringRes errorMessageRes: Int?,
  exception: Exception
): Boolean {
  Log.e(TAG_KIWIX, "Could not start an activity for intent = $intent", exception)
  errorMessageRes?.let { toast(it) }
  return false
}

/**
 * Returns the `Activity` backing this [Context], or `null` when nothing does.
 *
 * Unwraps [ContextWrapper]s, so a `ContextThemeWrapper` or Compose's `LocalContext` around an
 * activity resolves to that activity.
 */
fun Context.findActivity(): Activity? {
  var currentContext: Context? = this
  while (currentContext is ContextWrapper) {
    if (currentContext is Activity) return currentContext
    currentContext = currentContext.baseContext
  }
  return null
}

fun Context.isAirplaneModeOn(): Boolean =
  Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0

fun Context.fileProviderAuthority(): String = "$packageName.fileprovider"

/**
 * Picks between a singular and plural string resource based on [count], instead of relying on
 * Android's `<plurals>`/CLDR quantity system, which requires every locale to define every
 * grammatical quantity category (zero/one/two/few/many/other) applicable to that language.
 */
fun Resources.getCountString(
  @StringRes singularRes: Int,
  @StringRes pluralRes: Int,
  count: Int
): String = getString(if (count == 1) singularRes else pluralRes, count)
