/*
 * Kiwix Android
 * Copyright (c) 2024 Kiwix <android.kiwix.org>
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

import com.tonyodev.fetch2.Fetch
import com.tonyodev.fetch2.NetworkType.ALL
import com.tonyodev.fetch2.NetworkType.WIFI_ONLY
import com.tonyodev.fetch2.Request
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.kiwix.kiwixmobile.core.dao.DownloadRoomDao
import org.kiwix.kiwixmobile.core.data.remote.KiwixService
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.di.OPDSKiwixService
import org.kiwix.kiwixmobile.core.downloader.DownloadRequester
import org.kiwix.kiwixmobile.core.downloader.model.DownloadRequest
import org.kiwix.kiwixmobile.core.utils.AUTO_RETRY_MAX_ATTEMPTS
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.utils.files.Log
import javax.inject.Inject

class DownloadManagerRequester @Inject constructor(
  private val fetch: Fetch,
  private val kiwixDataStore: KiwixDataStore,
  private val downloadRoomDao: DownloadRoomDao,
  private val downloadMonitorServiceManager: DownloadMonitorServiceManager,
  @param:OPDSKiwixService private val kiwixService: KiwixService,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : DownloadRequester {
  override suspend fun enqueue(downloadRequest: DownloadRequest): Long {
    val request = downloadRequest.toFetchRequest(kiwixDataStore)
    fetch.enqueue(request)
    return request.id.toLong()
  }

  override fun cancel(downloadId: Long) {
    fetch.delete(
      id = downloadId.toInt(),
      func = null,
      func2 = {
        CoroutineScope(ioDispatcher).launch {
          downloadRoomDao.deleteDownloadByDownloadId(downloadId)
        }
      }
    )
    startDownloadMonitorService()
  }

  override fun retryDownload(downloadId: Long) {
    fetch.retry(
      id = downloadId.toInt(),
      func = null,
      func2 = {
        reEnqueueStaleDownload(downloadId)
      }
    )
    startDownloadMonitorService()
  }

  override fun pauseResumeDownload(downloadId: Long, isPause: Boolean) {
    if (isPause) {
      fetch.resume(downloadId.toInt(), null) {
        reEnqueueStaleDownload(downloadId)
      }
    } else {
      fetch.pause(downloadId.toInt())
    }
    startDownloadMonitorService()
  }

  private fun reEnqueueStaleDownload(downloadId: Long) {
    CoroutineScope(ioDispatcher).launch {
      downloadRoomDao.getEntityForDownloadId(downloadId)?.let { staleEntity ->
        staleEntity.url?.let { url ->
          val resolvedUrl = resolveDownloadUrl(url) ?: return@let
          downloadRoomDao.deleteDownloadByDownloadId(downloadId)
          downloadRoomDao.addIfDoesNotExist(
            resolvedUrl,
            staleEntity.toBook(),
            this@DownloadManagerRequester
          )
        }
      }
    }
  }

  @Suppress("TooGenericExceptionCaught")
  override suspend fun resolveDownloadUrl(bookUrl: String?): String? {
    if (bookUrl == null || !bookUrl.endsWith(".meta4", ignoreCase = true)) {
      return bookUrl
    }
    return try {
      kiwixService.getMetaLinks(bookUrl)?.relevantUrl?.value?.takeIf(String::isNotBlank)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e("DownloadManagerRequester", "Failed to resolve .meta4 URL", e)
      null
    }
  }

  override fun startDownloadMonitorService() {
    downloadMonitorServiceManager.startDownloadMonitorServiceIfOngoingDownloads()
  }
}

private suspend fun DownloadRequest.toFetchRequest(kiwixDataStore: KiwixDataStore) =
  Request("$uri", getDestination(kiwixDataStore)).apply {
    networkType = if (kiwixDataStore.wifiOnly.first()) WIFI_ONLY else ALL
    autoRetryMaxAttempts = AUTO_RETRY_MAX_ATTEMPTS
    groupId = ACTIVE_DOWNLOAD_NOTIFICATION_GROUP_ID
  }
