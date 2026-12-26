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

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ZimCookieStore @Inject constructor(
  private val persistence: ZimCookiePersistence
) {
  private val store: MutableMap<String, String> = persistence.load().toMutableMap()

  @Synchronized
  fun getAllFor(zimId: String): String? = store[zimId]

  @Synchronized
  fun save(zimId: String, cookie: String) {
    if (cookie.isEmpty() || cookie == "[]") {
      deleteAllFor(zimId)
      return
    }
    store[zimId] = cookie
    saveStore()
  }

  @Synchronized
  fun deleteAllFor(zimId: String) {
    store.remove(zimId)
    saveStore()
  }

  private fun saveStore() {
    persistence.save(store.toMap())
  }
}
