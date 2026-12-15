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

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.tonyodev.fetch2.Download
import com.tonyodev.fetch2.DownloadNotification
import com.tonyodev.fetch2.Status
import com.tonyodev.fetch2.util.DEFAULT_NOTIFICATION_TIMEOUT_AFTER_RESET
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.CoreApp
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.dao.DownloadRoomDao
import org.kiwix.kiwixmobile.core.di.modules.DownloaderModule
import org.kiwix.kiwixmobile.core.extensions.getCountString
import org.kiwix.kiwixmobile.core.utils.ACTIVE_DOWNLOAD_GROUP_KEY
import org.kiwix.kiwixmobile.core.utils.DOWNLOAD_NOTIFICATION_CHANNEL_ID
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import javax.inject.Singleton

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R])
class FetchDownloadNotificationManagerTest {
  private lateinit var context: Context
  private lateinit var fetchDownloadNotificationManager: FetchDownloadNotificationManager

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    // registerBroadcastReceiver() (called from the super constructor) reads
    // CoreApp.instance.applicationContext, so it must be populated before construction.
    val coreApp = mockk<CoreApp>()
    every { coreApp.applicationContext } returns context
    CoreApp.instance = coreApp
    fetchDownloadNotificationManager = FetchDownloadNotificationManager(
      context,
      mockk<DownloadRoomDao>(relaxed = true),
      UnconfinedTestDispatcher()
    )
  }

  private fun downloadNotification(
    status: Status,
    title: String,
    notificationId: Int = title.hashCode()
  ) =
    DownloadNotification().apply {
      this.status = status
      this.title = title
      this.notificationId = notificationId
    }

  private fun advanceClockBy(millis: Long) {
    ShadowSystemClock.advanceBy(Duration.ofMillis(millis))
  }

  private fun postSummary(vararg downloadNotifications: DownloadNotification) =
    fetchDownloadNotificationManager.updateGroupSummaryNotification(
      ZERO_GROUP_ID,
      newBuilder(),
      downloadNotifications.toList(),
      context
    )

  private fun newBuilder() = NotificationCompat.Builder(context, DOWNLOAD_NOTIFICATION_CHANNEL_ID)

  @Test
  fun `returns false and leaves the builder untouched when there are no active downloads`() {
    val builder = newBuilder()
    val downloadNotifications = listOf(
      downloadNotification(Status.COMPLETED, "Completed book"),
      downloadNotification(Status.FAILED, "Failed book")
    )

    val result = fetchDownloadNotificationManager.updateGroupSummaryNotification(
      ZERO_GROUP_ID,
      builder,
      downloadNotifications,
      context
    )

    assertFalse(result)
    assertNull(builder.build().group)
  }

  @Test
  fun `cancels a leftover group summary once no download is active`() {
    val notificationManager =
      context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val leftoverSummary = newBuilder()
      .setSmallIcon(android.R.drawable.stat_sys_download)
      .setGroup(ACTIVE_DOWNLOAD_GROUP_KEY)
      .setGroupSummary(true)
      .build()
    notificationManager.notify(ZERO_GROUP_ID, leftoverSummary)
    notificationManager.notify(DOWNLOAD_SERVICE_NOTIFICATION_ID, leftoverSummary)

    fetchDownloadNotificationManager.updateGroupSummaryNotification(
      ZERO_GROUP_ID,
      newBuilder(),
      listOf(downloadNotification(Status.COMPLETED, "Completed book")),
      context
    )

    assertTrue(notificationManager.activeNotifications.isEmpty())
  }

  @Test
  fun `shows a paused summary instead of a stale downloading count when all downloads pause`() {
    val notificationManager =
      context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fetchDownloadNotificationManager.postDownloadUpdate(fetchDownload(Status.PAUSED))

    val summary = notificationManager.activeNotifications.single { it.id == ZERO_GROUP_ID }
    assertTrue(NotificationCompat.isGroupSummary(summary.notification))
    assertEquals(
      context.getString(R.string.paused_state),
      summary.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    )
    assertEquals(
      listOf(PAUSED_FILE_NAME),
      summary.notification.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        ?.map { it.toString() }
    )

    fetchDownloadNotificationManager.postDownloadUpdate(fetchDownload(Status.DELETED))

    assertTrue(notificationManager.activeNotifications.none { it.id == ZERO_GROUP_ID })
  }

  @Test
  fun `keeps paused downloads in the summary while another download is active`() {
    fetchDownloadNotificationManager.postDownloadUpdate(fetchDownload(Status.PAUSED))
    val builder = newBuilder()

    val result = fetchDownloadNotificationManager.updateGroupSummaryNotification(
      ZERO_GROUP_ID,
      builder,
      listOf(downloadNotification(Status.DOWNLOADING, "Downloading book")),
      context
    )

    assertTrue(result)
    val notification = builder.build()
    assertEquals(
      context.resources.getCountString(
        R.string.downloading_files_count_singular,
        R.string.downloading_files_count_plural,
        2
      ),
      notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    )
    assertEquals(
      listOf("Downloading book", PAUSED_FILE_NAME),
      notification.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }
    )
  }

  private fun fetchDownload(status: Status) = mockk<Download>(relaxed = true).also {
    every { it.id } returns PAUSED_DOWNLOAD_ID
    every { it.group } returns ZERO_GROUP_ID
    every { it.status } returns status
    every { it.fileUri } returns Uri.parse("file:///downloads/$PAUSED_FILE_NAME")
    every { it.namespace } returns "LibGlobalFetchLib"
  }

  @Test
  fun `returns false for an empty download list`() {
    val builder = newBuilder()

    val result = fetchDownloadNotificationManager.updateGroupSummaryNotification(
      ZERO_GROUP_ID,
      builder,
      emptyList(),
      context
    )

    assertFalse(result)
  }

  @Test
  fun `returns true and builds a singular summary for exactly one active download`() {
    val builder = newBuilder()
    val downloadNotifications = listOf(downloadNotification(Status.DOWNLOADING, "Wikipedia"))

    val result = fetchDownloadNotificationManager.updateGroupSummaryNotification(
      ZERO_GROUP_ID,
      builder,
      downloadNotifications,
      context
    )

    assertTrue(result)
    val notification = builder.build()
    assertEquals(ACTIVE_DOWNLOAD_GROUP_KEY, notification.group)
    assertTrue(NotificationCompat.isGroupSummary(notification))
    assertEquals(
      context.resources.getCountString(
        R.string.downloading_files_count_singular,
        R.string.downloading_files_count_plural,
        1
      ),
      notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    )
    assertEquals(
      listOf("Wikipedia"),
      notification.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }
    )
  }

  @Test
  fun `returns true and counts downloading, paused and queued downloads together`() {
    val builder = newBuilder()
    val downloadNotifications = listOf(
      downloadNotification(Status.DOWNLOADING, "Downloading book"),
      downloadNotification(Status.PAUSED, "Paused book"),
      downloadNotification(Status.QUEUED, "Queued book")
    )

    val result = fetchDownloadNotificationManager.updateGroupSummaryNotification(
      ZERO_GROUP_ID,
      builder,
      downloadNotifications,
      context
    )

    assertTrue(result)
    val notification = builder.build()
    assertEquals(
      context.resources.getCountString(
        R.string.downloading_files_count_singular,
        R.string.downloading_files_count_plural,
        3
      ),
      notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    )
    assertEquals(
      setOf("Downloading book", "Paused book", "Queued book"),
      notification.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        ?.map { it.toString() }
        ?.toSet()
    )
  }

  @Test
  fun `excludes completed and failed downloads from the count and the line items`() {
    val builder = newBuilder()
    val downloadNotifications = listOf(
      downloadNotification(Status.DOWNLOADING, "Downloading book"),
      downloadNotification(Status.COMPLETED, "Completed book"),
      downloadNotification(Status.FAILED, "Failed book")
    )

    val result = fetchDownloadNotificationManager.updateGroupSummaryNotification(
      ZERO_GROUP_ID,
      builder,
      downloadNotifications,
      context
    )

    assertTrue(result)
    val notification = builder.build()
    assertEquals(
      context.resources.getCountString(
        R.string.downloading_files_count_singular,
        R.string.downloading_files_count_plural,
        1
      ),
      notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    )
    assertEquals(
      listOf("Downloading book"),
      notification.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }
    )
  }

  @Test
  fun `active download notification never times out so it is not re-posted as a new alert`() {
    val builder = newBuilder()
    val downloading = downloadNotification(Status.DOWNLOADING, "Wikipedia").apply {
      namespace = "LibkiwixDefaultFetchNamespace"
      progress = 10
    }

    fetchDownloadNotificationManager.updateNotification(builder, downloading, context)

    val notification = builder.build()
    assertEquals(DEFAULT_NOTIFICATION_TIMEOUT_AFTER_RESET, notification.timeoutAfter)
    assertTrue(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
  }

  @Test
  fun `skips re-posting a downloading notification within the repost interval`() {
    val downloading = downloadNotification(Status.DOWNLOADING, "Wikipedia")

    assertTrue(fetchDownloadNotificationManager.shouldUpdateNotification(downloading))
    advanceClockBy(MIN_NOTIFICATION_REPOST_INTERVAL_MS - 1)
    assertFalse(fetchDownloadNotificationManager.shouldUpdateNotification(downloading))
    advanceClockBy(1)
    assertTrue(fetchDownloadNotificationManager.shouldUpdateNotification(downloading))
  }

  @Test
  fun `throttles each download notification independently`() {
    val first = downloadNotification(Status.DOWNLOADING, "First", notificationId = 1)
    val second = downloadNotification(Status.DOWNLOADING, "Second", notificationId = 2)

    assertTrue(fetchDownloadNotificationManager.shouldUpdateNotification(first))
    assertTrue(fetchDownloadNotificationManager.shouldUpdateNotification(second))
    assertFalse(fetchDownloadNotificationManager.shouldUpdateNotification(first))
    assertFalse(fetchDownloadNotificationManager.shouldUpdateNotification(second))
  }

  @Test
  fun `throttles unchanged queued notifications alongside downloading notifications in the same group`() {
    val downloading = downloadNotification(Status.DOWNLOADING, "Downloading", notificationId = 1)
    val queued = downloadNotification(Status.QUEUED, "Queued", notificationId = 2)

    assertTrue(fetchDownloadNotificationManager.shouldUpdateNotification(downloading))
    assertTrue(fetchDownloadNotificationManager.shouldUpdateNotification(queued))

    advanceClockBy(MIN_NOTIFICATION_REPOST_INTERVAL_MS - 1)
    assertFalse(fetchDownloadNotificationManager.shouldUpdateNotification(downloading))
    assertFalse(fetchDownloadNotificationManager.shouldUpdateNotification(queued))

    // Transitioning the queued download to downloading posts immediately.
    val started = downloadNotification(Status.DOWNLOADING, "Queued", notificationId = 2)
    assertTrue(fetchDownloadNotificationManager.shouldUpdateNotification(started))

    advanceClockBy(1)
    assertTrue(fetchDownloadNotificationManager.shouldUpdateNotification(downloading))
  }

  @Test
  fun `posts a status change immediately even within the repost interval`() {
    assertTrue(
      fetchDownloadNotificationManager.shouldUpdateNotification(
        downloadNotification(Status.DOWNLOADING, "Wikipedia")
      )
    )
    assertTrue(
      fetchDownloadNotificationManager.shouldUpdateNotification(
        downloadNotification(Status.PAUSED, "Wikipedia")
      )
    )
    assertTrue(
      fetchDownloadNotificationManager.shouldUpdateNotification(
        downloadNotification(Status.DOWNLOADING, "Wikipedia")
      )
    )
  }

  @Test
  fun `re-posts a resumed download returning to the same status within the repost interval`() {
    val queued =
      downloadNotification(Status.QUEUED, PAUSED_FILE_NAME, notificationId = PAUSED_DOWNLOAD_ID)

    assertTrue(fetchDownloadNotificationManager.shouldUpdateNotification(queued))
    advanceClockBy(300)
    fetchDownloadNotificationManager.postDownloadUpdate(fetchDownload(Status.PAUSED))
    advanceClockBy(500)
    assertTrue(fetchDownloadNotificationManager.shouldUpdateNotification(queued))
  }

  @Test
  fun `never re-posts a completed download notification`() {
    assertFalse(
      fetchDownloadNotificationManager.shouldUpdateNotification(
        downloadNotification(Status.COMPLETED, "Wikipedia")
      )
    )
  }

  @Test
  fun `skips an unchanged group summary within the repost interval`() {
    val downloading = downloadNotification(Status.DOWNLOADING, "Wikipedia")

    assertTrue(postSummary(downloading))
    assertFalse(postSummary(downloading))
    advanceClockBy(MIN_NOTIFICATION_REPOST_INTERVAL_MS)
    assertTrue(postSummary(downloading))
  }

  @Test
  fun `posts the group summary immediately when the active downloads change`() {
    val first = downloadNotification(Status.DOWNLOADING, "First", notificationId = 1)
    val second = downloadNotification(Status.DOWNLOADING, "Second", notificationId = 2)

    assertTrue(postSummary(first))
    assertTrue(postSummary(first, second))
  }

  @Test
  fun `is provided as a singleton so only one broadcast receiver is registered`() {
    val provider = DownloaderModule.Companion::class.java.getDeclaredMethod(
      "provideFetchDownloadNotificationManager",
      Context::class.java,
      DownloadRoomDao::class.java,
      kotlinx.coroutines.CoroutineDispatcher::class.java
    )
    assertTrue(provider.isAnnotationPresent(Singleton::class.java))
  }

  companion object {
    private const val ZERO_GROUP_ID = 0
    private const val PAUSED_DOWNLOAD_ID = 42
    private const val PAUSED_FILE_NAME = "wikipedia_en_all.zim"
  }
}
