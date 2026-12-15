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

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.PendingIntent.FLAG_IMMUTABLE
import android.app.PendingIntent.FLAG_UPDATE_CURRENT
import android.app.PendingIntent.getActivity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.Builder
import androidx.core.content.ContextCompat
import com.tonyodev.fetch2.ACTION_TYPE_CANCEL
import com.tonyodev.fetch2.ACTION_TYPE_DELETE
import com.tonyodev.fetch2.ACTION_TYPE_INVALID
import com.tonyodev.fetch2.ACTION_TYPE_PAUSE
import com.tonyodev.fetch2.ACTION_TYPE_RESUME
import com.tonyodev.fetch2.ACTION_TYPE_RETRY
import com.tonyodev.fetch2.DefaultFetchNotificationManager
import com.tonyodev.fetch2.Download
import com.tonyodev.fetch2.DownloadNotification
import com.tonyodev.fetch2.DownloadNotification.ActionType.CANCEL
import com.tonyodev.fetch2.DownloadNotification.ActionType.DELETE
import com.tonyodev.fetch2.DownloadNotification.ActionType.PAUSE
import com.tonyodev.fetch2.DownloadNotification.ActionType.RESUME
import com.tonyodev.fetch2.DownloadNotification.ActionType.RETRY
import com.tonyodev.fetch2.EXTRA_ACTION_TYPE
import com.tonyodev.fetch2.EXTRA_DOWNLOAD_ID
import com.tonyodev.fetch2.EXTRA_GROUP_ACTION
import com.tonyodev.fetch2.EXTRA_NAMESPACE
import com.tonyodev.fetch2.EXTRA_NOTIFICATION_GROUP_ID
import com.tonyodev.fetch2.EXTRA_NOTIFICATION_ID
import com.tonyodev.fetch2.Fetch
import com.tonyodev.fetch2.R.drawable
import com.tonyodev.fetch2.R.string
import com.tonyodev.fetch2.Status
import com.tonyodev.fetch2.util.DEFAULT_NOTIFICATION_TIMEOUT_AFTER_RESET
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.CoreApp
import org.kiwix.kiwixmobile.core.Intents
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.dao.DownloadRoomDao
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.extensions.getCountString
import org.kiwix.kiwixmobile.core.main.CoreMainActivity
import org.kiwix.kiwixmobile.core.utils.ACTIVE_DOWNLOAD_GROUP_KEY
import org.kiwix.kiwixmobile.core.utils.DOWNLOAD_NOTIFICATION_CHANNEL_ID
import org.kiwix.kiwixmobile.core.utils.HUNDERED
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.kiwixmobile.core.zim_manager.Byte
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

const val DOWNLOAD_NOTIFICATION_TITLE = "OPEN_ZIM_FILE"
const val DOWNLOAD_NOTIFICATION_ID = "DOWNLOAD_NOTIFICATION_ID"
const val MIN_NOTIFICATION_REPOST_INTERVAL_MS = 1_900L

private val NOTIFICATION_REPLACED_OUTSIDE_UPDATE_STATUSES = setOf(
  Status.PAUSED,
  Status.CANCELLED,
  Status.REMOVED,
  Status.DELETED
)

// The constructor registers a broadcast receiver that is never unregistered, so there must be
// only one instance. Without this, DownloadMonitorService got a new one on every start.
@Singleton
class FetchDownloadNotificationManager @Inject constructor(
  @param:ApplicationContext val context: Context,
  private val downloadRoomDao: DownloadRoomDao,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : DefaultFetchNotificationManager(context) {
  private val notificationBuilderLock = Any()
  private val pausedDownloadTitles = mutableMapOf<Int, String>()
  private val lastPostedDownloadNotifications = ConcurrentHashMap<Int, Pair<Status, Long>>()
  private val lastPostedSummaryState = AtomicReference(emptyList<String>() to 0L)

  private val downloadNotificationManager: NotificationManager by lazy {
    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
  }

  override fun getChannelId(notificationId: Int, context: Context): String =
    DOWNLOAD_NOTIFICATION_CHANNEL_ID

  override fun getFetchInstanceForNamespace(namespace: String): Fetch = Fetch.getDefaultInstance()

  override fun registerBroadcastReceiver() {
    ContextCompat.registerReceiver(
      CoreApp.instance.applicationContext,
      broadcastReceiver,
      IntentFilter(notificationManagerAction),
      ContextCompat.RECEIVER_EXPORTED
    )
  }

  override fun createNotificationChannels(
    context: Context,
    notificationManager: NotificationManager
  ) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      if (notificationManager.getNotificationChannel(DOWNLOAD_NOTIFICATION_CHANNEL_ID) == null) {
        notificationManager.createNotificationChannel(
          createChannel(DOWNLOAD_NOTIFICATION_CHANNEL_ID, context)
        )
      }
    }
  }

  override fun updateGroupSummaryNotification(
    groupId: Int,
    notificationBuilder: NotificationCompat.Builder,
    downloadNotifications: List<DownloadNotification>,
    context: Context
  ): Boolean {
    val activeTitles = downloadNotifications
      .filter { it.isDownloading || it.isPaused || it.isQueued }
      .associate { it.notificationId to it.title }
    val pausedTitles = synchronized(pausedDownloadTitles) { pausedDownloadTitles.toMap() }
    val titles = activeTitles + pausedTitles.filterKeys { it !in activeTitles }
    if (titles.isEmpty()) {
      downloadNotificationManager.cancel(groupId)
      downloadNotificationManager.cancel(DOWNLOAD_SERVICE_NOTIFICATION_ID)
      return false
    }
    val summaryTitle = if (downloadNotifications.any { it.isDownloading || it.isQueued }) {
      context.resources.getCountString(
        R.string.downloading_files_count_singular,
        R.string.downloading_files_count_plural,
        titles.size
      )
    } else {
      context.getString(R.string.paused_state)
    }
    return isSummaryDueForRepost(listOf(summaryTitle) + titles.values) &&
      postGroupSummary(groupId, notificationBuilder, summaryTitle, titles.values)
  }

  private fun postGroupSummary(
    groupId: Int,
    notificationBuilder: NotificationCompat.Builder,
    summaryTitle: String,
    titles: Collection<String>
  ): Boolean {
    val style = NotificationCompat.InboxStyle()
    titles.forEach(style::addLine)
    notificationBuilder
      .setSmallIcon(android.R.drawable.stat_sys_download)
      .setContentTitle(summaryTitle)
      .setStyle(style)
      .setGroup(ACTIVE_DOWNLOAD_GROUP_KEY)
      .setGroupSummary(true)
      .setOnlyAlertOnce(true)
    return if (DownloadMonitorService.isDownloadMonitorServiceRunning) {
      // Reuse the foreground service notification as the group summary so it is not shown
      // as a separate generic notification.
      downloadNotificationManager.cancel(groupId)
      downloadNotificationManager.notify(
        DOWNLOAD_SERVICE_NOTIFICATION_ID,
        notificationBuilder.build()
      )
      false
    } else {
      true
    }
  }

  override fun postDownloadUpdate(download: Download): Boolean {
    synchronized(pausedDownloadTitles) {
      if (download.status == Status.PAUSED) {
        pausedDownloadTitles[download.id] = getDownloadNotificationTitle(download)
      } else {
        pausedDownloadTitles.remove(download.id)
      }
    }
    if (download.status in NOTIFICATION_REPLACED_OUTSIDE_UPDATE_STATUSES) {
      lastPostedDownloadNotifications.remove(download.id)
    }
    return super.postDownloadUpdate(download)
  }

  override fun shouldUpdateNotification(downloadNotification: DownloadNotification): Boolean {
    if (downloadNotification.isCompleted ||
      !super.shouldUpdateNotification(downloadNotification)
    ) {
      lastPostedDownloadNotifications.remove(downloadNotification.notificationId)
      return false
    }
    return isDueForRepost(downloadNotification)
  }

  private fun isDueForRepost(downloadNotification: DownloadNotification): Boolean {
    val now = SystemClock.elapsedRealtime()
    val lastPosted = lastPostedDownloadNotifications[downloadNotification.notificationId]
    val isRecentDuplicate = lastPosted?.first == downloadNotification.status &&
      now - lastPosted.second < MIN_NOTIFICATION_REPOST_INTERVAL_MS
    if (!isRecentDuplicate) {
      lastPostedDownloadNotifications[downloadNotification.notificationId] =
        downloadNotification.status to now
    }
    return !isRecentDuplicate
  }

  private fun isSummaryDueForRepost(summaryLines: List<String>): Boolean {
    val now = SystemClock.elapsedRealtime()
    val (lastLines, lastPostedAt) = lastPostedSummaryState.get()
    val isRecentDuplicate = summaryLines == lastLines &&
      now - lastPostedAt < MIN_NOTIFICATION_REPOST_INTERVAL_MS
    if (!isRecentDuplicate) {
      lastPostedSummaryState.set(summaryLines to now)
    }
    return !isRecentDuplicate
  }

  override fun getSubtitleText(
    context: Context,
    downloadNotification: DownloadNotification
  ): String = when {
    downloadNotification.isCompleted -> context.getString(R.string.complete)
    downloadNotification.isFailed -> context.getString(R.string.download_failed_state)
    downloadNotification.isQueued -> buildSubtitle(
      context.getString(R.string.resuming_state),
      downloadNotification.downloaded,
      downloadNotification.total
    )

    downloadNotification.isPaused -> buildSubtitle(
      context.getString(R.string.paused_state),
      downloadNotification.downloaded,
      downloadNotification.total
    )

    downloadNotification.etaInMilliSeconds < 0 -> context.getString(R.string.downloading_state)
    else -> buildSubtitle(
      super.getSubtitleText(context, downloadNotification),
      downloadNotification.downloaded,
      downloadNotification.total
    )
  }

  private fun buildSubtitle(
    mainText: String,
    downloaded: Long,
    total: Long
  ): String {
    val sizeText = getDownloadedSizeText(downloaded, total)
    return "$mainText • $sizeText"
  }

  private fun getDownloadedSizeText(downloadedBytes: Long, totalBytes: Long): String {
    if (downloadedBytes <= 0 || totalBytes <= 0) return ""
    val downloadedText = Byte("$downloadedBytes").humanReadable
    val totalText = Byte("$totalBytes").humanReadable
    return "$downloadedText/$totalText"
  }

  @RequiresApi(Build.VERSION_CODES.O)
  private fun createChannel(channelId: String, context: Context) =
    NotificationChannel(
      channelId,
      context.getString(string.fetch_notification_default_channel_name),
      NotificationManager.IMPORTANCE_DEFAULT
    ).apply {
      setSound(null, null)
      enableVibration(false)
    }

  @Suppress("LongMethod")
  override fun updateNotification(
    notificationBuilder: NotificationCompat.Builder,
    downloadNotification: DownloadNotification,
    context: Context
  ) {
    val smallIcon =
      if (downloadNotification.isDownloading) {
        android.R.drawable.stat_sys_download
      } else {
        android.R.drawable.stat_sys_download_done
      }
    val notificationTitle =
      downloadRoomDao.getEntityForFileName(downloadNotification.title)?.title
        ?: downloadNotification.title
    notificationBuilder.setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .setSmallIcon(smallIcon)
      .setContentTitle(notificationTitle)
      .setContentText(getSubtitleText(context, downloadNotification))
      .setOngoing(downloadNotification.isOnGoingNotification)
      .setGroup(ACTIVE_DOWNLOAD_GROUP_KEY)
      .setGroupSummary(false)
      .setOnlyAlertOnce(true)
    if (downloadNotification.isFailed || downloadNotification.isCompleted) {
      notificationBuilder.setProgress(ZERO, ZERO, false)
    } else {
      val progressIndeterminate = downloadNotification.progressIndeterminate
      val maxProgress = if (downloadNotification.progressIndeterminate) ZERO else HUNDERED
      val progress =
        if (downloadNotification.progress < ZERO) ZERO else downloadNotification.progress
      notificationBuilder.setProgress(maxProgress, progress, progressIndeterminate)
    }
    notificationBuilder.setTimeoutAfter(DEFAULT_NOTIFICATION_TIMEOUT_AFTER_RESET)
    when {
      downloadNotification.isDownloading ->
        notificationBuilder
          .addAction(
            drawable.fetch_notification_pause,
            context.getString(R.string.notification_pause_button_text),
            getActionPendingIntent(downloadNotification, DownloadNotification.ActionType.PAUSE)
          )
          .addAction(
            drawable.fetch_notification_cancel,
            context.getString(R.string.cancel),
            getActionPendingIntent(downloadNotification, DownloadNotification.ActionType.DELETE)
          )

      downloadNotification.isPaused ->
        notificationBuilder
          .addAction(
            drawable.fetch_notification_resume,
            context.getString(R.string.notification_resume_button_text),
            getActionPendingIntent(downloadNotification, DownloadNotification.ActionType.RESUME)
          )
          .addAction(
            drawable.fetch_notification_cancel,
            context.getString(R.string.cancel),
            getActionPendingIntent(downloadNotification, DownloadNotification.ActionType.DELETE)
          )

      downloadNotification.isQueued ->
        notificationBuilder
          .addAction(
            drawable.fetch_notification_cancel,
            context.getString(R.string.cancel),
            getActionPendingIntent(downloadNotification, DownloadNotification.ActionType.DELETE)
          )

      else -> Unit
    }
    notificationCustomisation(downloadNotification, notificationBuilder, context)
  }

  private fun notificationCustomisation(
    downloadNotification: DownloadNotification,
    notificationBuilder: NotificationCompat.Builder,
    context: Context
  ) {
    if (downloadNotification.isCompleted) {
      notificationBuilder.setContentIntent(
        getOpenActionPendingIntent(context, downloadNotification)
      )
      notificationBuilder.addAction(
        android.R.drawable.ic_menu_send,
        context.getString(R.string.open),
        getOpenActionPendingIntent(context, downloadNotification)
      )
    }
  }

  private fun getOpenActionPendingIntent(
    context: Context,
    downloadNotification: DownloadNotification
  ): PendingIntent =
    getOpenActionPendingIntent(
      context,
      downloadNotification.title,
      downloadNotification.notificationId
    )

  fun getOpenActionPendingIntent(
    context: Context,
    title: String,
    notificationId: Int
  ): PendingIntent {
    val internal =
      Intents.internal(CoreMainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        putExtra(DOWNLOAD_NOTIFICATION_TITLE, title)
        putExtra(DOWNLOAD_NOTIFICATION_ID, notificationId)
      }
    return getActivity(
      context,
      notificationId + 1,
      internal,
      FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT
    )
  }

  suspend fun showDownloadPauseNotification(
    fetch: Fetch,
    download: Download,
    isOffline: Boolean = false
  ) {
    val downloadTitle = getDownloadNotificationTitle(download)
    val notificationTitle = withContext(ioDispatcher) {
      downloadRoomDao.getEntityForFileName(downloadTitle)?.title ?: downloadTitle
    }

    val notificationBuilder = getNotificationBuilder(download.id, download.id)
    val pauseNotification =
      getPauseNotification(fetch, download, notificationBuilder, notificationTitle, isOffline)
    downloadNotificationManager.notify(download.id, pauseNotification)
  }

  private fun getPauseNotification(
    fetch: Fetch,
    download: Download,
    notificationBuilder: Builder,
    notificationTitle: String,
    isOffline: Boolean = false
  ): Notification {
    synchronized(notificationBuilderLock) {
      val subtitleText = if (isOffline) {
        buildSubtitle(
          context.getString(R.string.paused_offline_state),
          download.downloaded,
          download.total
        )
      } else {
        buildSubtitle(
          context.getString(R.string.paused_state),
          download.downloaded,
          download.total
        )
      }
      val builder = notificationBuilder
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle(notificationTitle)
        .setContentText(subtitleText)
        // Set the ongoing true so that could not cancel the pause notification.
        // However, on Android 14 and above user can cancel the notification by swipe right so we
        // can't control that see https://developer.android.com/about/versions/14/behavior-changes-all#non-dismissable-notifications
        .setOngoing(true)
        .setGroup(ACTIVE_DOWNLOAD_GROUP_KEY)
        .setGroupSummary(false)
        .setOnlyAlertOnce(true)
        .setProgress(HUNDERED, download.progress, false)
      builder
        .addAction(
          drawable.fetch_notification_resume,
          context.getString(R.string.notification_resume_button_text),
          if (isOffline) {
            // To disable the resume action when offline.
            null
          } else {
            getActionPendingIntent(fetch, download, DownloadNotification.ActionType.RESUME)
          }
        )
        .addAction(
          drawable.fetch_notification_cancel,
          context.getString(R.string.cancel),
          getActionPendingIntent(fetch, download, DownloadNotification.ActionType.DELETE)
        )
      return@getPauseNotification builder.build()
    }
  }

  private fun getActionPendingIntent(
    fetch: Fetch,
    download: Download,
    actionType: DownloadNotification.ActionType
  ): PendingIntent {
    val intent =
      Intent(notificationManagerAction).apply {
        putExtra(EXTRA_NAMESPACE, fetch.namespace)
        putExtra(EXTRA_DOWNLOAD_ID, download.id)
        putExtra(EXTRA_NOTIFICATION_ID, download.id)
        putExtra(EXTRA_GROUP_ACTION, false)
        putExtra(EXTRA_NOTIFICATION_GROUP_ID, download.id)
      }
    val action =
      when (actionType) {
        CANCEL -> ACTION_TYPE_CANCEL
        DELETE -> ACTION_TYPE_DELETE
        RESUME -> ACTION_TYPE_RESUME
        PAUSE -> ACTION_TYPE_PAUSE
        RETRY -> ACTION_TYPE_RETRY
        else -> ACTION_TYPE_INVALID
      }
    intent.putExtra(EXTRA_ACTION_TYPE, action)
    return PendingIntent.getBroadcast(
      context,
      download.id + action,
      intent,
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
  }
}

fun Download.isPaused() = status == Status.PAUSED
