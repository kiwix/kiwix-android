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

@file:Suppress("PackageNaming")

package org.kiwix.kiwixmobile.localFileTransfer

import android.net.Uri
import org.kiwix.kiwixmobile.core.zim_manager.Byte
import org.kiwix.kiwixmobile.localFileTransfer.WifiDirectManager.Companion.getFileName

/**
 * Helper class, part of the local file sharing module.
 *
 * Defines a file-item to represent the books/files being transferred.
 */
data class FileItem(
  val fileUri: Uri?,
  val fileName: String,
  val fileStatus: FileStatus = FileStatus.TO_BE_SENT,
  val progress: Int = 0,
  val transferredBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val bookTitle: String = "",
  val bookDescription: String = "",
  val bookFavicon: String? = null
) {
  val displayTitle: String
    get() = bookTitle.ifBlank { fileName }

  val sizeText: String
    get() = when {
      fileStatus == FileStatus.SENDING && totalBytes > 0L ->
        "${Byte(transferredBytes.toString()).humanReadable} / ${Byte(totalBytes.toString()).humanReadable}"

      fileStatus == FileStatus.SENDING && transferredBytes > 0L ->
        Byte(transferredBytes.toString()).humanReadable

      totalBytes > 0L -> Byte(totalBytes.toString()).humanReadable
      else -> ""
    }
  enum class FileStatus {
    TO_BE_SENT,
    SENDING,
    SENT,
    ERROR
  }

  constructor(fileUri: Uri) : this(fileUri, getFileName(fileUri)) // For sender devices

  constructor(fileName: String) : this(null, fileName) // For receiver devices
}
