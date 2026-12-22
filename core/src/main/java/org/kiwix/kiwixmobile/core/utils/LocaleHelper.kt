/*
 * Kiwix Android
 * Copyright (c) 2026 Kiwix <android.kiwix.org>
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

package org.kiwix.kiwixmobile.core.utils

import android.annotation.SuppressLint
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.flow.first
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import java.util.Locale

object LocaleHelper {
  @JvmStatic
  suspend fun getAppLocale(context: Context, kiwixDataStore: KiwixDataStore): Locale =
    getAppLocales(context, kiwixDataStore).first()

  @JvmStatic
  suspend fun getAppLocales(context: Context, kiwixDataStore: KiwixDataStore): List<Locale> {
    val appLocales = AppCompatDelegate.getApplicationLocales()
    return if (!appLocales.isEmpty) {
      (0 until appLocales.size()).mapNotNull { appLocales[it] }
        .ifEmpty { getSystemLocales(context) }
    } else {
      val pref = try {
        kiwixDataStore.prefLanguage.first()
      } catch (_: Exception) {
        ""
      }
      if (pref.isNotEmpty() && pref != Locale.ROOT.toString()) {
        listOf(Locale.forLanguageTag(pref))
      } else {
        getSystemLocales(context)
      }
    }
  }

  @JvmStatic
  suspend fun getAppLanguageCodes(context: Context, kiwixDataStore: KiwixDataStore): List<String> =
    languageCodesFromLocales(getAppLocales(context, kiwixDataStore))

  @JvmStatic
  fun languageCodesFromLocales(locales: List<Locale>): List<String> =
    locales
      .mapNotNull { locale ->
        runCatching {
          locale.isO3Language.ifEmpty { locale.language }
        }.getOrElse { locale.language }
          .takeIf { it.isNotBlank() }
      }
      .distinct()

  @JvmStatic
  suspend fun syncPrefLanguageWithAppLocales(
    kiwixDataStore: KiwixDataStore,
    appLocales: LocaleListCompat = AppCompatDelegate.getApplicationLocales()
  ) {
    val appLanguage = appLocales[0]?.language ?: Locale.ROOT.language
    if (kiwixDataStore.prefLanguage.first() != appLanguage) {
      kiwixDataStore.setPrefLanguage(appLanguage)
    }
  }

  fun getSystemLocale(context: Context): Locale =
    getSystemLocales(context).first()

  fun getSystemLocales(context: Context): List<Locale> =
    getSystemLocales(
      context,
      isAndroid13OrAbove = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    )

  @VisibleForTesting
  @SuppressLint("NewApi")
  internal fun getSystemLocales(context: Context, isAndroid13OrAbove: Boolean): List<Locale> {
    val systemServiceLocales = if (isAndroid13OrAbove) {
      runCatching {
        context.getSystemService(LocaleManager::class.java)?.systemLocales?.toLocaleList()
      }.getOrNull().orEmpty()
    } else {
      emptyList()
    }
    return systemServiceLocales
      .ifEmpty { localesOrEmpty(runCatching { Resources.getSystem()?.configuration }.getOrNull()) }
      .ifEmpty { localesOrEmpty(runCatching { context.resources?.configuration }.getOrNull()) }
      .ifEmpty { listOf(Locale.getDefault()) }
  }

  private fun localesOrEmpty(configuration: Configuration?): List<Locale> =
    configuration?.locales?.toLocaleList().orEmpty()

  private fun LocaleList.toLocaleList(): List<Locale> =
    (0 until size()).mapNotNull { get(it) }
}
