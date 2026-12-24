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

@file:Suppress("PackageNaming")

package org.kiwix.kiwixmobile.localFileTransfer

import org.json.JSONArray
import org.json.JSONObject

/**
 * Optional book metadata exchanged during the Wi-Fi Direct handshake after the legacy filename
 * list so newer receivers can display book details and byte progress while staying backward
 * compatible with older Kiwix versions.
 */
data class TransferBookMetadata(
  val title: String = "",
  val description: String = "",
  val totalBytes: Long = 0L,
  val favicon: String? = null
) {
  companion object {
    private const val KEY_TITLE = "title"
    private const val KEY_DESCRIPTION = "description"
    private const val KEY_TOTAL_BYTES = "totalBytes"
    private const val KEY_FAVICON = "favicon"

    fun encode(fileItems: List<FileItem>): String {
      val array = JSONArray()
      fileItems.forEach { item ->
        val obj = JSONObject().apply {
          put(KEY_TITLE, item.bookTitle)
          put(KEY_DESCRIPTION, item.bookDescription)
          put(KEY_TOTAL_BYTES, item.totalBytes)
          if (!item.bookFavicon.isNullOrBlank()) {
            put(KEY_FAVICON, item.bookFavicon)
          }
        }
        array.put(obj)
      }
      return array.toString()
    }

    fun decode(json: String): List<TransferBookMetadata> =
      runCatching {
        val array = JSONArray(json)
        List(array.length()) { index ->
          val obj = array.optJSONObject(index)
          TransferBookMetadata(
            title = obj?.optString(KEY_TITLE, "").orEmpty(),
            description = obj?.optString(KEY_DESCRIPTION, "").orEmpty(),
            totalBytes = obj?.optLong(KEY_TOTAL_BYTES, 0L) ?: 0L,
            favicon = obj?.optString(KEY_FAVICON, "")?.takeIf { it.isNotBlank() }
          )
        }
      }.getOrDefault(emptyList())
  }
}
