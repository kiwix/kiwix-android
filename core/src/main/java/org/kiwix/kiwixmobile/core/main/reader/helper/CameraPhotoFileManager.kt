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

package org.kiwix.kiwixmobile.core.main.reader.helper

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.extensions.fileProviderAuthority
import org.kiwix.kiwixmobile.core.utils.TAG_KIWIX
import org.kiwix.kiwixmobile.core.utils.files.Log
import java.io.File
import javax.inject.Inject

class CameraPhotoFileManager @Inject constructor(
  @param:ApplicationContext private val context: Context,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
  private var lastCapturedPhotoFile: File? = null

  suspend fun createTempPhotoFileOrNull(): File? =
    try {
      withContext(ioDispatcher) {
        discardPendingCapture()
        File.createTempFile(CAMERA_PHOTO_FILE_PREFIX, ".jpg", context.cacheDir).also {
          lastCapturedPhotoFile = it
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (ignore: Exception) {
      Log.e(TAG_KIWIX, "Failed to create temporary camera photo file", ignore)
      null
    }

  fun discardPendingCapture() {
    lastCapturedPhotoFile?.delete()
    lastCapturedPhotoFile = null
  }

  fun validateSelectedUri(uri: Uri?, isCameraCapture: Boolean): Uri? {
    val appFileProviderAuthority = context.fileProviderAuthority()
    val validUri = uri?.takeIf {
      if (it.scheme != ContentResolver.SCHEME_CONTENT) return@takeIf false
      val authority = it.authority?.substringAfterLast('@')
      !authority.isNullOrBlank() &&
        (isCameraCapture || !authority.equals(appFileProviderAuthority, ignoreCase = true))
    }
    if (validUri == null && isCameraCapture) {
      discardPendingCapture()
    }
    return validUri
  }

  suspend fun cleanupStaleFiles() {
    withContext(ioDispatcher) {
      runCatching {
        val currentFile = lastCapturedPhotoFile
        context.cacheDir.listFiles { file -> file.name.startsWith(CAMERA_PHOTO_FILE_PREFIX) }
          ?.filter { it != currentFile }
          ?.forEach { it.delete() }
      }.onFailure {
        it.printStackTrace()
      }
    }
  }

  private companion object {
    private const val CAMERA_PHOTO_FILE_PREFIX = "kiwix_photo_"
  }
}
