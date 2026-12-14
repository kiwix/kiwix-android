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

package org.kiwix.kiwixmobile.core.downloader

import com.tonyodev.fetch2.Error
import com.tonyodev.fetch2.Fetch
import com.tonyodev.fetch2.NetworkType
import com.tonyodev.fetch2.Request
import com.tonyodev.fetch2core.Func
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.kiwix.kiwixmobile.core.CoreApp
import org.kiwix.kiwixmobile.core.dao.DownloadRoomDao
import org.kiwix.kiwixmobile.core.dao.entities.DownloadRoomEntity
import org.kiwix.kiwixmobile.core.data.remote.KiwixService
import org.kiwix.kiwixmobile.core.downloader.downloadManager.DownloadManagerRequester
import org.kiwix.kiwixmobile.core.downloader.downloadManager.DownloadMonitorServiceManager
import org.kiwix.kiwixmobile.core.downloader.model.DownloadRequest
import org.kiwix.kiwixmobile.core.entity.LibkiwixBook
import org.kiwix.kiwixmobile.core.entity.MetaLinkNetworkEntity
import org.kiwix.kiwixmobile.core.main.CoreMainActivity
import org.kiwix.kiwixmobile.core.utils.AUTO_RETRY_MAX_ATTEMPTS
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.sharedFunctions.MainDispatcherRule

class DownloadManagerRequesterTest {
  private lateinit var fetch: Fetch
  private lateinit var kiwixDataStore: KiwixDataStore
  private lateinit var context: CoreApp
  private lateinit var downloadRoomDao: DownloadRoomDao
  private lateinit var requester: DownloadManagerRequester
  private lateinit var mainActivity: CoreMainActivity
  private lateinit var downloadMonitorServiceManager: DownloadMonitorServiceManager
  private lateinit var kiwixService: KiwixService

  @RegisterExtension
  @JvmField
  var mainDispatcherRule = MainDispatcherRule()

  @BeforeEach
  fun setup() {
    fetch = mockk(relaxed = true)
    kiwixDataStore = mockk(relaxed = true)
    downloadRoomDao = mockk(relaxed = true)
    mainActivity = mockk(relaxed = true)
    context = mockk(relaxed = true)
    downloadMonitorServiceManager = mockk(relaxed = true)
    kiwixService = mockk(relaxed = true)
    every { kiwixDataStore.selectedStorage } returns flowOf("/storage/emulated/0")
    every { kiwixDataStore.wifiOnly } returns flowOf(false)
  }

  private fun createRequester() {
    requester = DownloadManagerRequester(
      fetch,
      kiwixDataStore,
      downloadRoomDao,
      downloadMonitorServiceManager,
      kiwixService,
      mainDispatcherRule.dispatcher
    )
  }

  @Test
  fun `cancel should call fetch delete`() = runTest {
    createRequester()
    val downloadId = 42L

    requester.cancel(downloadId)

    verify {
      fetch.delete(
        id = downloadId.toInt(),
        func = null,
        func2 = any<Func<Error>>()
      )
    }
    verify { downloadMonitorServiceManager.startDownloadMonitorServiceIfOngoingDownloads() }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `cancel should remove from Room DB when Fetch returns error`() = runTest {
    createRequester()
    val downloadId = 42L
    val errorCallbackSlot = slot<Func<Error>>()
    every {
      fetch.delete(
        id = downloadId.toInt(),
        func = null,
        func2 = capture(errorCallbackSlot)
      )
    } answers {
      errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
      fetch
    }

    requester.cancel(downloadId)
    advanceUntilIdle()
    verify { downloadRoomDao.deleteDownloadByDownloadId(downloadId) }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `retryDownload should call fetch retry`() = runTest {
    createRequester()
    val downloadId = 42L

    requester.retryDownload(downloadId)

    verify {
      fetch.retry(
        id = downloadId.toInt(),
        func = null,
        func2 = any<Func<Error>>()
      )
    }
    advanceUntilIdle()
    verify { downloadMonitorServiceManager.startDownloadMonitorServiceIfOngoingDownloads() }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `retryDownload should re-enqueue when Fetch returns error`() = runTest {
    createRequester()
    val downloadId = 42L
    val errorCallbackSlot = slot<Func<Error>>()
    every {
      fetch.retry(
        id = downloadId.toInt(),
        func = null,
        func2 = capture(errorCallbackSlot)
      )
    } answers {
      errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
      fetch
    }
    val staleEntity = mockk<DownloadRoomEntity>(relaxed = true)
    every { staleEntity.url } returns "https://example.com/test.zim"
    every { downloadRoomDao.getEntityForDownloadId(downloadId) } returns staleEntity

    requester.retryDownload(downloadId)
    advanceUntilIdle()
    verify { downloadRoomDao.getEntityForDownloadId(downloadId) }
    verify { downloadRoomDao.deleteDownloadByDownloadId(downloadId) }
    coVerify(exactly = 0) { kiwixService.getMetaLinks(any()) }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `retryDownload should resolve meta4 url and preserve book metadata when re-enqueueing stale download`() =
    runTest {
      createRequester()
      val downloadId = 42L
      val meta4Url = "https://download.kiwix.org/zim/test.zim.meta4"
      val resolvedUrl = "https://mirror.example.org/zim/test.zim"
      val errorCallbackSlot = slot<Func<Error>>()
      every {
        fetch.retry(
          id = downloadId.toInt(),
          func = null,
          func2 = capture(errorCallbackSlot)
        )
      } answers {
        errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
        fetch
      }
      val book = LibkiwixBook().apply {
        id = "book-id"
        title = "Test Book"
        url = meta4Url
      }
      val staleEntity = DownloadRoomEntity(downloadId = downloadId, book = book)
      val metaLink = mockk<MetaLinkNetworkEntity> {
        every { relevantUrl } returns mockk {
          every { value } returns resolvedUrl
        }
      }
      every { downloadRoomDao.getEntityForDownloadId(downloadId) } returns staleEntity
      coEvery { kiwixService.getMetaLinks(meta4Url) } returns metaLink

      requester.retryDownload(downloadId)
      advanceUntilIdle()

      coVerify { kiwixService.getMetaLinks(meta4Url) }
      verify { downloadRoomDao.deleteDownloadByDownloadId(downloadId) }
      coVerify {
        downloadRoomDao.addIfDoesNotExist(
          eq(resolvedUrl),
          match { it.id == "book-id" && it.title == "Test Book" && it.url == meta4Url },
          requester
        )
      }
    }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `pauseResumeDownload should resolve meta4 url when resuming a stale download`() =
    runTest {
      createRequester()
      val downloadId = 42L
      val meta4Url = "https://download.kiwix.org/zim/test.zim.meta4"
      val resolvedUrl = "https://mirror.example.org/zim/test.zim"
      val errorCallbackSlot = slot<Func<Error>>()
      every {
        fetch.resume(
          id = downloadId.toInt(),
          func = null,
          func2 = capture(errorCallbackSlot)
        )
      } answers {
        errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
        fetch
      }
      val book = LibkiwixBook().apply {
        id = "book-id"
        title = "Test Book"
        url = meta4Url
      }
      val staleEntity = DownloadRoomEntity(downloadId = downloadId, book = book)
      val metaLink = mockk<MetaLinkNetworkEntity> {
        every { relevantUrl } returns mockk {
          every { value } returns resolvedUrl
        }
      }
      every { downloadRoomDao.getEntityForDownloadId(downloadId) } returns staleEntity
      coEvery { kiwixService.getMetaLinks(meta4Url) } returns metaLink

      requester.pauseResumeDownload(downloadId, isPause = true)
      advanceUntilIdle()

      coVerify { kiwixService.getMetaLinks(meta4Url) }
      verify { downloadRoomDao.deleteDownloadByDownloadId(downloadId) }
      coVerify {
        downloadRoomDao.addIfDoesNotExist(
          eq(resolvedUrl),
          match { it.id == "book-id" && it.title == "Test Book" && it.url == meta4Url },
          requester
        )
      }
    }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `retryDownload should preserve Room row when meta4 resolution returns null`() =
    runTest {
      createRequester()
      val downloadId = 42L
      val meta4Url = "https://download.kiwix.org/zim/test.zim.meta4"
      val errorCallbackSlot = slot<Func<Error>>()
      every {
        fetch.retry(
          id = downloadId.toInt(),
          func = null,
          func2 = capture(errorCallbackSlot)
        )
      } answers {
        errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
        fetch
      }
      val staleEntity = mockk<DownloadRoomEntity>(relaxed = true)
      every { staleEntity.url } returns meta4Url
      every { downloadRoomDao.getEntityForDownloadId(downloadId) } returns staleEntity
      coEvery { kiwixService.getMetaLinks(meta4Url) } returns null

      requester.retryDownload(downloadId)
      advanceUntilIdle()

      coVerify { kiwixService.getMetaLinks(meta4Url) }
      verify(exactly = 0) { downloadRoomDao.deleteDownloadByDownloadId(any<Long>()) }
      coVerify(exactly = 0) { downloadRoomDao.addIfDoesNotExist(any(), any(), any()) }
    }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `retryDownload should preserve Room row when meta4 resolution returns blank`() =
    runTest {
      createRequester()
      val downloadId = 42L
      val meta4Url = "https://download.kiwix.org/zim/test.zim.meta4"
      val errorCallbackSlot = slot<Func<Error>>()
      every {
        fetch.retry(
          id = downloadId.toInt(),
          func = null,
          func2 = capture(errorCallbackSlot)
        )
      } answers {
        errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
        fetch
      }
      val staleEntity = mockk<DownloadRoomEntity>(relaxed = true)
      every { staleEntity.url } returns meta4Url
      val metaLink = mockk<MetaLinkNetworkEntity> {
        every { relevantUrl } returns mockk {
          every { value } returns "   "
        }
      }
      every { downloadRoomDao.getEntityForDownloadId(downloadId) } returns staleEntity
      coEvery { kiwixService.getMetaLinks(meta4Url) } returns metaLink

      requester.retryDownload(downloadId)
      advanceUntilIdle()

      coVerify { kiwixService.getMetaLinks(meta4Url) }
      verify(exactly = 0) { downloadRoomDao.deleteDownloadByDownloadId(any<Long>()) }
      coVerify(exactly = 0) { downloadRoomDao.addIfDoesNotExist(any(), any(), any()) }
    }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `retryDownload should preserve Room row when meta4 resolution throws`() =
    runTest {
      createRequester()
      val downloadId = 42L
      val meta4Url = "https://download.kiwix.org/zim/test.zim.meta4"
      val errorCallbackSlot = slot<Func<Error>>()
      every {
        fetch.retry(
          id = downloadId.toInt(),
          func = null,
          func2 = capture(errorCallbackSlot)
        )
      } answers {
        errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
        fetch
      }
      val staleEntity = mockk<DownloadRoomEntity>(relaxed = true)
      every { staleEntity.url } returns meta4Url
      every { downloadRoomDao.getEntityForDownloadId(downloadId) } returns staleEntity
      coEvery { kiwixService.getMetaLinks(meta4Url) } throws RuntimeException("Network error")

      requester.retryDownload(downloadId)
      advanceUntilIdle()

      coVerify { kiwixService.getMetaLinks(meta4Url) }
      verify(exactly = 0) { downloadRoomDao.deleteDownloadByDownloadId(any<Long>()) }
      coVerify(exactly = 0) { downloadRoomDao.addIfDoesNotExist(any(), any(), any()) }
    }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `retryDownload should preserve Room row when meta4 resolution throws CancellationException`() =
    runTest {
      createRequester()
      val downloadId = 42L
      val meta4Url = "https://download.kiwix.org/zim/test.zim.meta4"
      val errorCallbackSlot = slot<Func<Error>>()
      every {
        fetch.retry(
          id = downloadId.toInt(),
          func = null,
          func2 = capture(errorCallbackSlot)
        )
      } answers {
        errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
        fetch
      }
      val staleEntity = mockk<DownloadRoomEntity>(relaxed = true)
      every { staleEntity.url } returns meta4Url
      every { downloadRoomDao.getEntityForDownloadId(downloadId) } returns staleEntity
      coEvery { kiwixService.getMetaLinks(meta4Url) } throws CancellationException("Cancelled")

      requester.retryDownload(downloadId)
      advanceUntilIdle()

      coVerify { kiwixService.getMetaLinks(meta4Url) }
      verify(exactly = 0) { downloadRoomDao.deleteDownloadByDownloadId(any<Long>()) }
      coVerify(exactly = 0) { downloadRoomDao.addIfDoesNotExist(any(), any(), any()) }
    }

  @Test
  fun `resolveDownloadUrl should return null when bookUrl is null`() = runTest {
    createRequester()

    val result = requester.resolveDownloadUrl(null)

    Assertions.assertNull(result)
    coVerify(exactly = 0) { kiwixService.getMetaLinks(any()) }
  }

  @Test
  fun `resolveDownloadUrl should return the url unchanged when it is not a meta4 link`() =
    runTest {
      createRequester()
      val url = "https://download.kiwix.org/zim/test.zim"

      val result = requester.resolveDownloadUrl(url)

      Assertions.assertEquals(url, result)
      coVerify(exactly = 0) { kiwixService.getMetaLinks(any()) }
    }

  @Test
  fun `resolveDownloadUrl should resolve a meta4 url regardless of extension case`() = runTest {
    createRequester()
    val meta4Url = "https://download.kiwix.org/zim/test.zim.META4"
    val resolvedUrl = "https://mirror.example.org/zim/test.zim"
    val metaLink = mockk<MetaLinkNetworkEntity> {
      every { relevantUrl } returns mockk {
        every { value } returns resolvedUrl
      }
    }
    coEvery { kiwixService.getMetaLinks(meta4Url) } returns metaLink

    val result = requester.resolveDownloadUrl(meta4Url)

    Assertions.assertEquals(resolvedUrl, result)
  }

  @Test
  fun `resolveDownloadUrl should return null when relevantUrl value is null`() = runTest {
    createRequester()
    val meta4Url = "https://download.kiwix.org/zim/test.zim.meta4"
    val metaLink = mockk<MetaLinkNetworkEntity> {
      every { relevantUrl } returns mockk {
        every { value } returns null
      }
    }
    coEvery { kiwixService.getMetaLinks(meta4Url) } returns metaLink

    val result = requester.resolveDownloadUrl(meta4Url)

    Assertions.assertNull(result)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `retryDownload should not re-enqueue when stale entity is null`() = runTest {
    createRequester()
    val downloadId = 42L
    val errorCallbackSlot = slot<Func<Error>>()
    every {
      fetch.retry(
        id = downloadId.toInt(),
        func = null,
        func2 = capture(errorCallbackSlot)
      )
    } answers {
      errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
      fetch
    }
    every { downloadRoomDao.getEntityForDownloadId(downloadId) } returns null

    requester.retryDownload(downloadId)
    advanceUntilIdle()
    verify(exactly = 0) { downloadRoomDao.deleteDownloadByDownloadId(any<Long>()) }
  }

  @Test
  fun `pauseResumeDownload should call fetch resume when isPause is true`() = runTest {
    createRequester()
    val downloadId = 42L

    requester.pauseResumeDownload(downloadId, isPause = true)

    verify {
      fetch.resume(
        id = downloadId.toInt(),
        func = null,
        func2 = any<Func<Error>>()
      )
    }
    verify { downloadMonitorServiceManager.startDownloadMonitorServiceIfOngoingDownloads() }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `pauseResumeDownload should re-enqueue when resuming a stale download`() = runTest {
    createRequester()
    val downloadId = 42L
    val url = "https://example.com/test.zim"
    val errorCallbackSlot = slot<Func<Error>>()
    every {
      fetch.resume(
        id = downloadId.toInt(),
        func = null,
        func2 = capture(errorCallbackSlot)
      )
    } answers {
      errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
      fetch
    }
    val staleEntity = mockk<DownloadRoomEntity>(relaxed = true)
    every { staleEntity.url } returns url
    every { downloadRoomDao.getEntityForDownloadId(downloadId) } returns staleEntity

    requester.pauseResumeDownload(downloadId, isPause = true)

    advanceUntilIdle()

    verify { downloadRoomDao.getEntityForDownloadId(downloadId) }
    verify { downloadRoomDao.deleteDownloadByDownloadId(downloadId) }
    coVerify { downloadRoomDao.addIfDoesNotExist(eq(url), any(), requester) }
    coVerify(exactly = 0) { kiwixService.getMetaLinks(any()) }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `pauseResumeDownload should call fetch pause when isPause is false`() = runTest {
    createRequester()
    val downloadId = 42L

    requester.pauseResumeDownload(downloadId, isPause = false)
    advanceUntilIdle()
    verify { fetch.pause(id = downloadId.toInt()) }
    verify { downloadMonitorServiceManager.startDownloadMonitorServiceIfOngoingDownloads() }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `pauseResumeDownload should not re-enqueue when stale entity has null url`() = runTest {
    createRequester()
    val downloadId = 42L
    val errorCallbackSlot = slot<Func<Error>>()
    every {
      fetch.resume(
        id = downloadId.toInt(),
        func = null,
        func2 = capture(errorCallbackSlot)
      )
    } answers {
      errorCallbackSlot.captured.call(Error.REQUEST_DOES_NOT_EXIST)
      fetch
    }
    val staleEntity = mockk<DownloadRoomEntity>(relaxed = true)
    every { staleEntity.url } returns null
    every { downloadRoomDao.getEntityForDownloadId(downloadId) } returns staleEntity

    requester.pauseResumeDownload(downloadId, isPause = true)
    advanceUntilIdle()
    verify(exactly = 0) { downloadRoomDao.deleteDownloadByDownloadId(any<Long>()) }
  }

  @Test
  fun `enqueue should create fetch request with WiFi only config`() = runTest {
    createRequester()
    val downloadRequest = mockk<DownloadRequest>(relaxed = true)

    every { kiwixDataStore.wifiOnly } returns flowOf(true)

    val requestSlot = slot<Request>()
    every { fetch.enqueue(capture(requestSlot)) } returns fetch

    val id = requester.enqueue(downloadRequest)

    Assertions.assertEquals(requestSlot.captured.id.toLong(), id)
    Assertions.assertEquals(NetworkType.WIFI_ONLY, requestSlot.captured.networkType)
    Assertions.assertEquals(AUTO_RETRY_MAX_ATTEMPTS, requestSlot.captured.autoRetryMaxAttempts)
  }

  @Test
  fun `enqueue should create fetch request with all network config`() = runTest {
    createRequester()
    val downloadRequest = mockk<DownloadRequest>(relaxed = true)

    every { kiwixDataStore.wifiOnly } returns flowOf(false)

    val requestSlot = slot<Request>()
    every { fetch.enqueue(capture(requestSlot)) } returns fetch

    val id = requester.enqueue(downloadRequest)

    Assertions.assertEquals(requestSlot.captured.id.toLong(), id)
    Assertions.assertEquals(NetworkType.ALL, requestSlot.captured.networkType)
    Assertions.assertEquals(AUTO_RETRY_MAX_ATTEMPTS, requestSlot.captured.autoRetryMaxAttempts)
  }
}
