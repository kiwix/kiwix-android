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

package org.kiwix.kiwixmobile.zimManager.libraryView

import com.tonyodev.fetch2.Error
import com.tonyodev.fetch2.Status
import org.kiwix.kiwixmobile.core.downloader.model.DownloadModel
import org.kiwix.kiwixmobile.core.downloader.model.DownloadState
import org.kiwix.kiwixmobile.core.downloader.model.Seconds
import org.kiwix.kiwixmobile.core.entity.LibkiwixBook
import org.kiwix.kiwixmobile.core.zim_manager.KiwixTag
import org.kiwix.kiwixmobile.zimManager.Fat32Checker
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState.CanWrite4GbFile
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState.CannotWrite4GbFile
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState.DetectingFileSystem
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState.NotEnoughSpaceFor4GbFile

sealed class LibraryListItem {
  abstract val id: Long

  data class DividerItem constructor(
    override val id: Long,
    val sectionTitle: String
  ) : LibraryListItem()

  data class BookItem constructor(
    val book: LibkiwixBook,
    val fileSystemState: FileSystemState,
    val tags: List<KiwixTag> = KiwixTag.from(book.tags),
    override val id: Long = book.id.hashCode().toLong()
  ) : LibraryListItem() {
    val canBeDownloaded: Boolean =
      when (fileSystemState) {
        DetectingFileSystem, CannotWrite4GbFile -> book.isLessThan4GB()
        NotEnoughSpaceFor4GbFile, CanWrite4GbFile -> true
      }

    // The generated equals() would delegate to LibkiwixBook.equals(), which only
    // compares `id` - that would hide a metadata-only update (e.g. a corrected
    // title) for the same book from anything relying on structural equality
    // (StateFlow conflation, Compose recomposition skipping).
    override fun equals(other: Any?): Boolean =
      other is BookItem &&
        id == other.id &&
        fileSystemState == other.fileSystemState &&
        tags == other.tags &&
        book.isSameContentAs(other.book)

    override fun hashCode(): Int = listOf(id, fileSystemState, tags, book.id).hashCode()

    companion object {
      private fun LibkiwixBook.isLessThan4GB(): Boolean {
        val parsedSize = size.toLongOrNull()
        return parsedSize == null ||
          parsedSize < Fat32Checker.FOUR_GIGABYTES_IN_BYTES
      }
    }
  }

  data class LibraryDownloadItem(
    val downloadId: Long,
    val favIconUrl: String,
    val title: String,
    val description: String?,
    val bytesDownloaded: Long,
    val totalSizeBytes: Long,
    val progress: Int,
    val eta: Seconds,
    val downloadState: DownloadState,
    override val id: Long,
    val currentDownloadState: Status,
    val downloadError: Error
  ) : LibraryListItem() {
    val readableEta: CharSequence = eta.takeIf { it.seconds > 0L }?.toHumanReadableTime().orEmpty()

    constructor(downloadModel: DownloadModel) : this(
      downloadModel.downloadId,
      downloadModel.book.favicon,
      downloadModel.book.title,
      downloadModel.book.description,
      downloadModel.bytesDownloaded,
      downloadModel.totalSizeOfDownload,
      downloadModel.progress,
      Seconds(downloadModel.etaInMilliSeconds / 1000L),
      DownloadState.from(downloadModel.state, downloadModel.error, downloadModel.book.url),
      downloadModel.book.id.hashCode().toLong(),
      downloadModel.state,
      downloadModel.error
    )
  }
}
