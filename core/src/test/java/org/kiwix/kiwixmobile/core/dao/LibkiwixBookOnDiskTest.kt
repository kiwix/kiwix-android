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

package org.kiwix.kiwixmobile.core.dao

import android.os.FileObserver
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kiwix.kiwixmobile.core.reader.ZimFileReader
import org.kiwix.kiwixmobile.core.utils.StorageDeviceProvider
import java.io.File

// inotify sets this flag on every event about a directory, and FileObserver passes it on.
private const val IN_ISDIR = 0x40000000

@OptIn(ExperimentalCoroutinesApi::class)
class LibkiwixBookOnDiskTest {
  @TempDir
  lateinit var appSpecificDir: File

  private val zimFileReaderFactory: ZimFileReader.Factory = mockk()
  private val storageDeviceProvider: StorageDeviceProvider = mockk()

  private fun TestScope.createLibkiwixBookOnDisk(): LibkiwixBookOnDisk {
    coEvery { storageDeviceProvider.getAppSpecificDirs() } returns listOf(appSpecificDir)
    coEvery { zimFileReaderFactory.create(any(), any()) } returns null
    return LibkiwixBookOnDisk(
      mockk(relaxed = true),
      mockk(relaxed = true),
      mockk(relaxed = true),
      storageDeviceProvider,
      zimFileReaderFactory,
      { mockk<DownloadRoomDao>(relaxed = true) },
      mockk(relaxed = true),
      StandardTestDispatcher(testScheduler)
    )
  }

  @Test
  fun `handleFileSystemEvent adds the ZIM files of a directory moved into a watched directory`() =
    runTest {
      assertMovedInDirectoryIsScanned(FileObserver.MOVED_TO or IN_ISDIR)
    }

  @Test
  fun `handleFileSystemEvent adds the ZIM files of a moved in directory without the flag`() =
    runTest {
      assertMovedInDirectoryIsScanned(FileObserver.MOVED_TO)
    }

  private suspend fun TestScope.assertMovedInDirectoryIsScanned(event: Int) {
    val libkiwixBookOnDisk = createLibkiwixBookOnDisk()
    advanceUntilIdle()
    val zimFile = File(appSpecificDir, "moved/wiki.zim").apply {
      parentFile?.mkdirs()
      writeText("")
    }

    libkiwixBookOnDisk.handleFileSystemEvent(appSpecificDir, "moved", event)
    advanceUntilIdle()

    coVerify {
      zimFileReaderFactory.create(match { it.file?.path == zimFile.path }, false)
    }
  }

  @Test
  fun `handleFileSystemEvent on a deleted directory also unwatches its subdirectories`() =
    runTest {
      val parentDir = File(appSpecificDir, "parent").apply { mkdirs() }
      val childDir = File(parentDir, "child").apply { mkdirs() }

      val libkiwixBookOnDisk = createLibkiwixBookOnDisk()
      advanceUntilIdle()
      // Both directories were discovered by the initial recursive scan.
      assertThat(libkiwixBookOnDisk.isWatchingDirectory(parentDir)).isTrue()
      assertThat(libkiwixBookOnDisk.isWatchingDirectory(childDir)).isTrue()

      // Deleting "parent" only fires one event, for "parent" itself, not for "child".
      libkiwixBookOnDisk.handleFileSystemEvent(appSpecificDir, "parent", FileObserver.DELETE)
      advanceUntilIdle()

      assertThat(libkiwixBookOnDisk.isWatchingDirectory(parentDir)).isFalse()
      assertThat(libkiwixBookOnDisk.isWatchingDirectory(childDir)).isFalse()
    }
}
