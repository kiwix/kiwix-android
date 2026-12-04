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
import org.kiwix.kiwixmobile.core.base.BaseBroadcastReceiver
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
  runCatching {
    startActivityWithContext(intent)
  }.onFailure {
    // Fallback to the general All Files Access settings list
    startActivityWithContext(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
  }
}

fun Context.navigateToAppSettings() {
  startActivityWithContext(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.fromParts("package", packageName, null)
    }
  )
}

/**
 * Starts [intent] regardless of whether the receiver is an `Activity` context.
 *
 * Several of these navigation helpers are called with non-activity contexts (e.g. the `Application`
 * injected into ViewModels), and `startActivity()` throws `AndroidRuntimeException` then unless
 * [Intent.FLAG_ACTIVITY_NEW_TASK] is set. The flag is only added when no `Activity` backs the
 * context, so that activity-initiated navigation keeps running in the caller's own task instead of
 * being pushed into a separate one.
 */
fun Context.startActivityWithContext(intent: Intent) {
  if (findActivity() == null) {
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  startActivity(intent)
}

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
