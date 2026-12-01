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

package org.kiwix.kiwixmobile.core.downloader.downloadManager

import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.utils.files.Log
import org.kiwix.kiwixmobile.core.utils.files.saf.DocumentTree
import org.kiwix.kiwixmobile.core.utils.files.saf.DocumentTree.Companion.PARTIAL_SUFFIX
import org.kiwix.kiwixmobile.core.utils.files.saf.LibraryFolder
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Decides where a download is written, and turns a finished download into a book location.
 *
 * - SAF library folder: a `<name>.part` document, renamed when complete.
 * - Default `Documents/Kiwix` without direct write access: a pending MediaStore row, published
 *   when complete. Needs no permission, so it is what Play builds use.
 * - Anything else: a plain file path, as before.
 *
 * MediaStore deletes pending rows that are left untouched for about a week, so a download that
 * stays paused that long starts over.
 */
@Singleton
class DownloadTargets @Inject constructor(
  @param:ApplicationContext private val context: Context,
  private val kiwixDataStore: KiwixDataStore,
  private val libraryFolder: LibraryFolder
) {
  private data class ExistingFile(val location: String, val name: String, val size: Long)

  private val resolver: ContentResolver get() = context.contentResolver

  /** Path or content:// URI Fetch should write [fileName] to. */
  suspend fun create(fileName: String): String {
    val storage = File(kiwixDataStore.selectedStorage.first())
    val inTree = libraryFolder.activeTreeUri()?.let { treeTarget(it, fileName) }
    val viaMediaStore = inTree == null &&
      libraryFolder.isPublicDocuments(storage) &&
      usesMediaStore()
    val contentTarget = inTree ?: if (viaMediaStore) mediaStoreTarget(fileName) else null
    return contentTarget?.let { "$it" }
      ?: uniqueFile(File(storage, LibraryFolder.KIWIX_DIRECTORY), fileName).path
  }

  /** Finds a byte-identical copy in the selected library folder, if one already exists. */
  suspend fun findExistingCopy(source: File): String? {
    val sourceHash = sha256(source.path) ?: return null
    val sourceSize = source.length()
    return libraryCandidates(source.name).firstOrNull { candidate ->
      sameSize(candidate.size, sourceSize) && sha256(candidate.location) == sourceHash
    }?.location
  }

  /** Publishes a download and drops its new copy when the folder already has identical bytes. */
  @Suppress("ReturnCount", "TooGenericExceptionCaught")
  suspend fun finishAndDeduplicate(target: String): String? {
    val published = finish(target) ?: return null
    return try {
      val name = locationName(published)?.removeSuffix(PARTIAL_SUFFIX)
        ?: return published
      val size = locationSize(published)
      val hash = sha256(published) ?: return published
      val existing = libraryCandidates(name).firstOrNull { candidate ->
        candidate.location != published &&
          candidate.location != target &&
          sameSize(candidate.size, size) &&
          sha256(candidate.location) == hash
      } ?: return published
      val duplicateTarget = if (
        ContentUriStorageResolver.isContentUri(published) &&
        DocumentTree.isDocumentInTree(published.toUri())
      ) {
        published
      } else {
        target
      }
      if (deleteTarget(duplicateTarget)) {
        existing.location
      } else {
        Log.e(TAG, "Could not remove duplicate download $target")
        published
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      Log.e(TAG, "Could not check for a duplicate of $published: $error")
      published
    }
  }

  /** Removes an incomplete or unregistered target without touching its source file. */
  fun deleteTarget(target: String): Boolean = runCatching {
    if (ContentUriStorageResolver.isContentUri(target)) {
      if (DocumentTree.isDocumentInTree(target.toUri())) {
        DocumentTree(resolver).delete(target.toUri())
      } else {
        resolver.delete(target.toUri(), null, null) > 0
      }
    } else {
      File(target).delete()
    }
  }.getOrDefault(false)

  /**
   * Publishes a finished download and returns where the book can be read from: a file path
   * when we may open it directly, otherwise its content:// URI. Null if it vanished.
   */
  fun finish(target: String): String? =
    when {
      !ContentUriStorageResolver.isContentUri(target) -> target
      DocumentTree.isDocumentInTree(target.toUri()) -> finishTreeDocument(target.toUri())
      else -> finishMediaStoreRow(target.toUri())
    }

  private suspend fun libraryCandidates(fileName: String): List<ExistingFile> {
    val treeUri = libraryFolder.activeTreeUri()
    if (treeUri != null) {
      val tree = DocumentTree(resolver)
      val pending = ArrayDeque<String>().apply { add(tree.rootDocumentId(treeUri)) }
      val visited = mutableSetOf<String>()
      val candidates = mutableListOf<ExistingFile>()
      while (pending.isNotEmpty()) {
        val parentId = pending.removeFirst()
        if (!visited.add(parentId)) continue
        tree.listChildren(treeUri, parentId).forEach { entry ->
          when {
            entry.isDirectory && !entry.name.startsWith(".") -> pending.add(entry.documentId)
            !entry.isDirectory && sameBookName(fileName, entry.name) ->
              candidates += ExistingFile("${entry.uri}", entry.name, entry.size)
          }
        }
      }
      return candidates
    }

    val storage = File(kiwixDataStore.selectedStorage.first())
    val directory = File(storage, LibraryFolder.KIWIX_DIRECTORY)
    val candidates = directory.listFiles().orEmpty()
      .filter { it.isFile && sameBookName(fileName, it.name) }
      .map { ExistingFile(it.path, it.name, it.length()) }
      .toMutableList()
    if (libraryFolder.isPublicDocuments(storage) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      candidates += mediaStoreCandidates(fileName)
    }
    return candidates
  }

  @RequiresApi(Build.VERSION_CODES.Q)
  private fun mediaStoreCandidates(fileName: String): List<ExistingFile> {
    val result = mutableListOf<ExistingFile>()
    val cursor = resolver.query(
      mediaStoreCollection(),
      arrayOf(
        MediaColumns._ID,
        MediaColumns.DISPLAY_NAME,
        MediaColumns.SIZE,
        MediaColumns.IS_PENDING
      ),
      "${MediaColumns.RELATIVE_PATH} LIKE ?",
      arrayOf("$RELATIVE_PATH%"),
      null
    ) ?: return result
    cursor.use {
      val idColumn = it.getColumnIndexOrThrow(MediaColumns._ID)
      val nameColumn = it.getColumnIndexOrThrow(MediaColumns.DISPLAY_NAME)
      val sizeColumn = it.getColumnIndexOrThrow(MediaColumns.SIZE)
      val pendingColumn = it.getColumnIndexOrThrow(MediaColumns.IS_PENDING)
      while (it.moveToNext()) {
        val name = it.getString(nameColumn).orEmpty()
        if (it.getInt(pendingColumn) == 0 && sameBookName(fileName, name)) {
          val uri = Uri.withAppendedPath(mediaStoreCollection(), "${it.getLong(idColumn)}")
          result += ExistingFile("$uri", name, it.getLong(sizeColumn))
        }
      }
    }
    return result
  }

  private fun sameBookName(first: String, second: String): Boolean =
    normalizeBookName(first).equals(normalizeBookName(second), ignoreCase = true)

  private fun normalizeBookName(name: String): String =
    name.replace(Regex("\\s+\\(\\d+\\)$"), "")
      .replace(Regex("\\s+\\(\\d+\\)(?=\\.[^.]+$)"), "")

  private fun locationName(location: String): String? =
    if (!ContentUriStorageResolver.isContentUri(location)) {
      File(location).name
    } else {
      val uri = location.toUri()
      if (DocumentTree.isDocumentInTree(uri)) {
        DocumentTree(resolver).stat(uri)?.name
      } else {
        resolver.query(uri, arrayOf(MediaColumns.DISPLAY_NAME), null, null, null)?.use {
          if (it.moveToFirst()) it.getString(0) else null
        }
      }
    }

  private fun locationSize(location: String): Long =
    if (!ContentUriStorageResolver.isContentUri(location)) {
      File(location).length()
    } else {
      val uri = location.toUri()
      if (DocumentTree.isDocumentInTree(uri)) {
        DocumentTree(resolver).stat(uri)?.size ?: -1L
      } else {
        resolver.query(uri, arrayOf(MediaColumns.SIZE), null, null, null)?.use {
          if (it.moveToFirst()) it.getLong(0) else -1L
        } ?: -1L
      }
    }

  private fun sha256(location: String): String? = runCatching {
    val input = if (ContentUriStorageResolver.isContentUri(location)) {
      resolver.openInputStream(location.toUri())
    } else {
      File(location).inputStream()
    } ?: return null
    val digest = MessageDigest.getInstance("SHA-256")
    input.use { stream ->
      val buffer = ByteArray(HASH_BUFFER_SIZE)
      while (true) {
        val count = stream.read(buffer)
        if (count < 0) break
        digest.update(buffer, 0, count)
      }
    }
    digest.digest().joinToString("") { byte ->
      (byte.toInt() and BYTE_HEX_MASK).toString(HEX_RADIX).padStart(BYTE_HEX_WIDTH, '0')
    }
  }.getOrNull()

  private fun sameSize(candidateSize: Long, sourceSize: Long): Boolean =
    candidateSize <= 0L || candidateSize == sourceSize

  private fun uniqueFile(directory: File, fileName: String): File {
    val original = File(directory, fileName)
    if (!original.exists()) return original
    val dot = fileName.lastIndexOf('.')
    val stem = if (dot > 0) fileName.substring(0, dot) else fileName
    val extension = if (dot > 0) fileName.substring(dot) else ""
    var suffix = 1
    var candidate: File
    do {
      candidate = File(directory, "$stem ($suffix)$extension")
      suffix++
    } while (candidate.exists())
    return candidate
  }

  /**
   * Whether the Documents default is written through MediaStore. Direct paths work with All
   * Files Access, or on Android 10 non-Play builds under legacy storage with the write grant.
   */
  suspend fun usesMediaStore(): Boolean =
    when {
      Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> false
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> !Environment.isExternalStorageManager()
      else -> kiwixDataStore.isPlayStoreBuild.first() || !hasWritePermission()
    }

  private fun hasWritePermission() =
    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
      PackageManager.PERMISSION_GRANTED

  private fun treeTarget(tree: Uri, fileName: String): Uri? {
    val documentTree = DocumentTree(resolver)
    val partName = "$fileName$PARTIAL_SUFFIX"
    // Reuse a partial file from an earlier attempt so a re-enqueued download resumes into it.
    return documentTree.findChild(tree, documentTree.rootDocumentId(tree), partName)?.uri
      ?: documentTree.createDocument(tree, partName)
  }

  private fun finishTreeDocument(document: Uri): String? {
    val documentTree = DocumentTree(resolver)
    val name = documentTree.stat(document)?.name ?: return null
    val finished = if (name.endsWith(PARTIAL_SUFFIX)) {
      documentTree.rename(document, name.removeSuffix(PARTIAL_SUFFIX))
    } else {
      document
    }
    return finished?.let { "$it" }
  }

  private fun mediaStoreTarget(fileName: String): Uri? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      runCatching { findPendingRow(fileName) ?: insertPendingRow(fileName) }
        .onFailure { Log.e(TAG, "MediaStore insert failed for $fileName: $it") }
        .getOrNull()
    } else {
      null
    }

  @RequiresApi(Build.VERSION_CODES.Q)
  private fun insertPendingRow(fileName: String): Uri? =
    resolver.insert(
      mediaStoreCollection(),
      ContentValues().apply {
        put(MediaColumns.DISPLAY_NAME, fileName)
        put(MediaColumns.MIME_TYPE, DocumentTree.ZIM_MIME_TYPE)
        put(MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
        put(MediaColumns.IS_PENDING, 1)
      }
    )

  @RequiresApi(Build.VERSION_CODES.Q)
  private fun findPendingRow(fileName: String): Uri? {
    val selection = "${MediaColumns.DISPLAY_NAME}=? AND ${MediaColumns.RELATIVE_PATH}=?"
    val args = arrayOf(fileName, RELATIVE_PATH)
    val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      resolver.query(
        mediaStoreCollection(),
        arrayOf(MediaColumns._ID),
        Bundle().apply {
          putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
          putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
          putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        },
        null
      )
    } else {
      @Suppress("DEPRECATION")
      resolver.query(
        MediaStore.setIncludePending(mediaStoreCollection()),
        arrayOf(MediaColumns._ID),
        selection,
        args,
        null
      )
    }
    return cursor?.use {
      if (it.moveToFirst()) Uri.withAppendedPath(mediaStoreCollection(), "${it.getLong(0)}") else null
    }
  }

  private fun finishMediaStoreRow(row: Uri): String? =
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        resolver.update(row, ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null)
      }
      // Our own MediaStore files are readable by path; that avoids holding a descriptor.
      @Suppress("DEPRECATION")
      val path = resolver.query(row, arrayOf(MediaColumns.DATA), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
      path?.takeIf { File(it).canRead() } ?: "$row"
    }.onFailure { Log.e(TAG, "Could not publish $row: $it") }.getOrNull()

  @RequiresApi(Build.VERSION_CODES.Q)
  private fun mediaStoreCollection(): Uri =
    MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

  companion object {
    private const val TAG = "DownloadTargets"
    private const val HASH_BUFFER_SIZE = 64 * 1024
    private const val BYTE_HEX_MASK = 0xFF
    private const val HEX_RADIX = 16
    private const val BYTE_HEX_WIDTH = 2
    val RELATIVE_PATH = "${Environment.DIRECTORY_DOCUMENTS}/${LibraryFolder.KIWIX_DIRECTORY}/"
  }
}
