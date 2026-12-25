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

package org.kiwix.kiwixmobile.core.main.note.helper

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.kiwix.kiwixmobile.core.main.note.AddNoteDialogConfig
import org.kiwix.kiwixmobile.core.reader.ZimFileReader.Companion.CONTENT_PREFIX
import org.kiwix.kiwixmobile.core.reader.ZimReaderContainer
import org.kiwix.kiwixmobile.core.utils.StorageUtils.getNotesDirectory
import java.io.File
import javax.inject.Inject

private const val ARTICLE_NAMESPACE = "A/"
private const val ENCODED_SLASH = "%2F"

class NoteMetadataFactory @Inject constructor(
  @param:ApplicationContext private val context: Context
) {
  fun create(config: AddNoteDialogConfig, zimReaderContainer: ZimReaderContainer): NoteMetadata {
    val noteListItem = config.noteListItem

    val zimFileName = noteListItem?.zimReaderSource?.toDatabase()
      ?: zimReaderContainer.zimReaderSource?.toDatabase()
      ?: zimReaderContainer.name
    val zimFileTitle = noteListItem?.title ?: zimReaderContainer.zimFileTitle
    val zimId = noteListItem?.zimId ?: zimReaderContainer.id.orEmpty()
    val zimReaderSource = noteListItem?.zimReaderSource ?: zimReaderContainer.zimReaderSource
    val favicon = noteListItem?.favicon ?: zimReaderContainer.favicon

    val articleTitle = noteListItem?.title?.substringAfter(": ")
      ?: (config.currentWebViewTitle ?: config.articleTitle)

    val zimFileUrl = noteListItem?.zimUrl ?: config.currentWebViewUrl.orEmpty()

    val zimNoteDirectoryName = run {
      val name = getTextAfterLastSlashWithoutExtension(zimFileName.orEmpty())
      name.ifEmpty { zimFileTitle }.orEmpty()
    }

    // A saved note keeps the file it was saved in, so its folder and name come from that path.
    // The name is not searched for in the path, because it can also appear in the folder name
    // (e.g. the article "2026" in "wikipedia_en_all_maxi_2026-10").
    val savedNoteFile = noteListItem?.noteFilePath?.takeIf(String::isNotBlank)?.let(::File)

    val articleNoteFileName =
      getArticleNoteFileName(savedNoteFile, config.currentWebViewUrl, articleTitle)
    val zimNotesDirectory = getZimNotesDirectory(savedNoteFile, zimNoteDirectoryName)

    return NoteMetadata(
      zimFileName = zimFileName,
      zimFileTitle = zimFileTitle,
      zimId = zimId,
      zimReaderSource = zimReaderSource,
      favicon = favicon,
      articleTitle = articleTitle,
      zimFileUrl = zimFileUrl,
      zimNoteDirectoryName = zimNoteDirectoryName,
      articleNoteFileName = articleNoteFileName,
      zimNotesDirectory = zimNotesDirectory,
      isZimFileExist = zimFileName != null,
      isExistingNote = noteListItem != null
    )
  }

  private fun getArticleNoteFileName(
    savedNoteFile: File?,
    currentWebViewUrl: String?,
    articleTitle: String?
  ): String =
    savedNoteFile?.nameWithoutExtension
      ?: currentWebViewUrl?.takeIf(String::isNotBlank)
        ?.let(::getNoteFileNameFromUrl)
        ?.takeIf(String::isNotEmpty)
      ?: articleTitle.orEmpty()

  private fun getZimNotesDirectory(savedNoteFile: File?, zimNoteDirectoryName: String): String =
    savedNoteFile?.parent?.let { "$it/" }
      ?: "${getNotesDirectory(context)}$zimNoteDirectoryName/"

  private fun getTextAfterLastSlashWithoutExtension(path: String): String =
    path.substringAfterLast('/', "").substringBeforeLast('.')

  /**
   * The note file is named after the article's whole path in the ZIM file, so that two articles
   * never share a note file: "blog/index.html" and "news/index.html" were both "index", and
   * "www.example.com/about/" had no name at all and fell back to the page title.
   *
   * - The "https://kiwix.app/" prefix and the "A/" namespace of older ZIM files are removed, so
   *   flat paths (e.g. "A/Earth") keep the name they had before ("Earth").
   * - Article names can contain dots (e.g. "U.S._Climate_Alliance"), so only the ".html"/".htm"
   *   extension used by older ZIM files is removed.
   * - "/" is replaced by "%2F", so the note stays one file in the ZIM's notes folder.
   */
  private fun getNoteFileNameFromUrl(url: String): String =
    url.removePrefix(CONTENT_PREFIX)
      .removePrefix(ARTICLE_NAMESPACE)
      .removeSuffix(".html")
      .removeSuffix(".htm")
      .replace("/", ENCODED_SLASH)
}

data class NoteMetadata(
  val zimFileName: String?,
  val zimFileTitle: String?,
  val zimId: String,
  val zimReaderSource: org.kiwix.kiwixmobile.core.reader.ZimReaderSource?,
  val favicon: String?,
  val articleTitle: String?,
  val zimFileUrl: String,
  val zimNoteDirectoryName: String,
  val articleNoteFileName: String,
  val zimNotesDirectory: String,
  val isZimFileExist: Boolean,
  val isExistingNote: Boolean = false
) {
  fun getNoteTitle(): String =
    if (zimFileTitle != null && isExistingNote) {
      zimFileTitle
    } else {
      "${zimFileTitle.orEmpty()}: $articleTitle"
    }
}
