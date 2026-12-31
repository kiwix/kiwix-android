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

package org.kiwix.kiwixmobile.core.reader.cookies

import android.content.Context
import android.util.AtomicFile
import androidx.core.util.readText
import androidx.core.util.writeText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.utils.files.Log
import java.io.File
import javax.inject.Inject

private const val TAG = "ZimCookies"
private const val SAVE_DELAY_MS = 1500L

interface ZimCookiePersistence {
  fun load(): Map<String, String>
  fun save(values: Map<String, String>)
}

class CookiePersistenceInFiles @Inject constructor(
  @ApplicationContext context: Context,
  @IoDispatcher ioDispatcher: CoroutineDispatcher
) : ZimCookiePersistence {
  private val file = AtomicFile(File(context.filesDir, "zimCookies.json"))
  private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
  private var saveJob: Job? = null

  override fun load(): Map<String, String> {
    if (!file.baseFile.exists()) return emptyMap()
    return runCatching {
      val json = JSONObject(file.readText())
      json.keys().asSequence().associateWith { json.getString(it) }
    }.getOrElse {
      Log.e(TAG, "unable to read cookies", it)
      emptyMap()
    }
  }

  override fun save(values: Map<String, String>) {
    saveJob?.cancel()
    saveJob = scope.launch {
      delay(SAVE_DELAY_MS)
      saveToFile(values)
    }
  }

  @Synchronized
  private fun saveToFile(values: Map<String, String>) {
    runCatching { file.writeText(JSONObject(values).toString()) }
      .onFailure { Log.e(TAG, "unable to save cookies", it) }
  }
}
