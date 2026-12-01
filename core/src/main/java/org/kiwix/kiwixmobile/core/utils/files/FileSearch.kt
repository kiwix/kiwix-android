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

package org.kiwix.kiwixmobile.core.utils.files

import android.content.Context
import android.net.Uri
import android.provider.MediaStore.Files
import android.provider.MediaStore.MediaColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.mhutti1.utils.storage.StorageDevice
import eu.mhutti1.utils.storage.StorageDeviceUtils
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.extensions.forEachRow
import org.kiwix.kiwixmobile.core.extensions.get
import org.kiwix.kiwixmobile.core.utils.files.saf.DocumentEntry
import org.kiwix.kiwixmobile.core.utils.files.saf.DocumentTree
import java.io.File
import javax.inject.Inject

class FileSearch @Inject constructor(
  @param:ApplicationContext private val context: Context,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
  private val zimFileExtensions = arrayOf("zim", "zimaa")

  fun scan(
    scanningProgressListener: ScanningProgressListener
  ): Flow<List<File>> {
    val fileSystemFlow = flow {
      emit(scanFileSystem(scanningProgressListener))
    }.flowOn(ioDispatcher)

    val mediaStoreFlow = flow {
      emit(scanMediaStore())
    }.flowOn(ioDispatcher)

    return combine(fileSystemFlow, mediaStoreFlow) { filesSystemFiles, mediaStoreFiles ->
      filesSystemFiles + mediaStoreFiles
    }
  }

  /**
   * Finds ZIM files inside a SAF tree the user granted. Unlike [scan] the result is document
   * URIs, since such files may have no file path we are allowed to open.
   */
  suspend fun scanTree(
    treeUri: Uri,
    scanningProgressListener: ScanningProgressListener? = null
  ): List<Uri> = withContext(ioDispatcher) {
    DocumentTree(context.contentResolver)
      .findZimFiles(treeUri) { scanned ->
        // The directory count is only known at the end of a tree walk.
        scanningProgressListener?.onProgressUpdate(scanned, scanned + 1)
      }
      .map(DocumentEntry::uri)
  }

  private fun scanMediaStore() =
    mutableListOf<File>().apply {
      queryMediaStore()
        ?.forEachRow { cursor ->
          File(cursor.get<String>(MediaColumns.DATA))
            .takeIf { it.canRead() && isNotInTrashFolder(it) }
            ?.also(::add)
        }
    }

  // Exclude any file in trash folder.
  private fun isNotInTrashFolder(it: File) =
    !Regex("/\\.Trash/").containsMatchIn(it.path)

  private fun queryMediaStore() =
    context.contentResolver
      .query(
        Files.getContentUri("external"),
        arrayOf(MediaColumns.DATA),
        MediaColumns.DATA + " like ? or " + MediaColumns.DATA + " like ? or " +
          MediaColumns.DATA + " like ? or " + MediaColumns.DATA + " like ?",
        arrayOf(
          "%." + zimFileExtensions[0],
          "%." + zimFileExtensions[1],
          "%." + zimFileExtensions[0] + " (%)",
          "%." + zimFileExtensions[1] + " (%)"
        ),
        null
      )

  private suspend fun scanFileSystem(scanningProgressListener: ScanningProgressListener): List<File> {
    val directoryRoots = directoryRoots()
    val totalDirectories = directoryRoots.size
    var processedDirectories = 0

    return directoryRoots.fold(mutableListOf<File>()) { acc, root ->
      acc.apply {
        addAll(
          scanDirectory(root).also {
            // Increment the count of processed directories and notify the progress
            processedDirectories++
            scanningProgressListener.onProgressUpdate(processedDirectories, totalDirectories)
          }
        )
      }
    }.distinctBy { it.canonicalPath }
  }

  private suspend fun directoryRoots() =
    StorageDeviceUtils.getReadableStorage(context, ioDispatcher).map(StorageDevice::name)

  private fun scanDirectory(directory: String): List<File> = File(directory).walk()
    .onEnter { dir ->
      // Excluding the "data," "obb," "hidden folders," and "Trash" folders from scanning is
      // justified for several reasons. The "Trash" folder contains deleted files,
      // making it unnecessary for scanning. Additionally,
      // the "data" and "obb" folders are specifically designed for the
      // app's private directory, and users usually do not store ZIM files there.
      // Most file managers prohibit direct copying of files into these directories.
      // Therefore, scanning these folders is not essential. Moreover,
      // such scans consume time, given the presence of numerous files written by other apps,
      // which are irrelevant to our application.
      !dir.name.equals(".Trash", ignoreCase = true) &&
        !dir.name.equals("data", ignoreCase = true) &&
        !dir.name.equals("obb", ignoreCase = true) &&
        !dir.name.startsWith(".", ignoreCase = true)
    }.filter {
      DocumentTree.isZimName(it.name)
    }.toList()
}

internal fun String.isAny(vararg suffixes: String) =
  suffixes.any { endsWith(it) }
