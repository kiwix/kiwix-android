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
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.extensions.fileProviderAuthority
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R])
class CameraPhotoFileManagerTest {
  private lateinit var context: Context
  private lateinit var cameraPhotoFileManager: CameraPhotoFileManager

  @Before
  fun setup() {
    context = ApplicationProvider.getApplicationContext()
    context.cacheDir.listFiles { file -> file.name.startsWith("kiwix_photo_") }
      ?.forEach { it.delete() }
    cameraPhotoFileManager = CameraPhotoFileManager(context, UnconfinedTestDispatcher())
  }

  @Test
  fun `createTempPhotoFileOrNull creates a jpg in the cache dir`() = runTest {
    val photoFile = cameraPhotoFileManager.createTempPhotoFileOrNull()

    assertNotNull(photoFile)
    assertTrue(photoFile!!.exists())
    assertTrue(photoFile.name.startsWith("kiwix_photo_"))
    assertTrue(photoFile.name.endsWith(".jpg"))
    assertEquals(context.cacheDir, photoFile.parentFile)
  }

  @Test
  fun `createTempPhotoFileOrNull deletes the previously created file`() = runTest {
    val firstFile = cameraPhotoFileManager.createTempPhotoFileOrNull()!!
    assertTrue(firstFile.exists())

    val secondFile = cameraPhotoFileManager.createTempPhotoFileOrNull()!!

    assertFalse(firstFile.exists())
    assertTrue(secondFile.exists())
  }

  @Test
  fun `discardPendingCapture deletes the last created file`() = runTest {
    val photoFile = cameraPhotoFileManager.createTempPhotoFileOrNull()!!
    assertTrue(photoFile.exists())

    cameraPhotoFileManager.discardPendingCapture()

    assertFalse(photoFile.exists())
  }

  @Test
  fun `discardPendingCapture is a no-op when nothing was created`() = runTest {
    cameraPhotoFileManager.discardPendingCapture()
    // Nothing to assert beyond not throwing.
  }

  @Test
  fun `cleanupStaleFiles deletes leftover photo files but keeps the current one`() = runTest {
    val staleFile = File.createTempFile("kiwix_photo_", ".jpg", context.cacheDir)
    val unrelatedFile = File.createTempFile("some_other_file_", ".txt", context.cacheDir)
    val currentFile = cameraPhotoFileManager.createTempPhotoFileOrNull()!!

    cameraPhotoFileManager.cleanupStaleFiles()

    assertFalse(staleFile.exists())
    assertTrue(unrelatedFile.exists())
    assertTrue(currentFile.exists())

    unrelatedFile.delete()
  }

  private fun mockContentUri(authority: String): Uri = mockk {
    every { scheme } returns ContentResolver.SCHEME_CONTENT
    every { this@mockk.authority } returns authority
  }

  @Test
  fun `validateSelectedUri returns the uri for a gallery result`() {
    val galleryUri = mockContentUri(authority = "com.android.providers.media.documents")

    val result = cameraPhotoFileManager.validateSelectedUri(galleryUri, isCameraCapture = false)

    assertEquals(galleryUri, result)
  }

  @Test
  fun `validateSelectedUri returns null for a non-content scheme`() {
    val fileUri = mockk<Uri> {
      every { scheme } returns ContentResolver.SCHEME_FILE
    }

    val result = cameraPhotoFileManager.validateSelectedUri(fileUri, isCameraCapture = false)

    assertNull(result)
  }

  @Test
  fun `validateSelectedUri returns null when a gallery pick leaks this app's own FileProvider uri`() =
    runTest {
      val appPrivateUri = mockContentUri(authority = context.fileProviderAuthority())

      val result = cameraPhotoFileManager.validateSelectedUri(appPrivateUri, isCameraCapture = false)

      assertNull(result)
    }

  @Test
  fun `validateSelectedUri returns null for a user-id-prefixed FileProvider authority`() {
    val prefixedUri = mockContentUri(authority = "0@${context.fileProviderAuthority()}")

    val result = cameraPhotoFileManager.validateSelectedUri(prefixedUri, isCameraCapture = false)

    assertNull(result)
  }

  @Test
  fun `validateSelectedUri accepts this app's own FileProvider uri for a camera capture`() {
    val capturedUri = mockContentUri(authority = context.fileProviderAuthority())

    val result = cameraPhotoFileManager.validateSelectedUri(capturedUri, isCameraCapture = true)

    assertEquals(capturedUri, result)
  }

  @Test
  fun `validateSelectedUri discards the pending capture file when the capture result is rejected`() =
    runTest {
      val photoFile = cameraPhotoFileManager.createTempPhotoFileOrNull()!!
      assertTrue(photoFile.exists())

      val result = cameraPhotoFileManager.validateSelectedUri(null, isCameraCapture = true)

      assertNull(result)
      assertFalse(photoFile.exists())
    }
}
