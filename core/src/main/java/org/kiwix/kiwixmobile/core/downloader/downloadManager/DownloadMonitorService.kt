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
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.PendingIntent.FLAG_IMMUTABLE
import android.app.PendingIntent.FLAG_UPDATE_CURRENT
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.tonyodev.fetch2.Download
import com.tonyodev.fetch2.Error
import com.tonyodev.fetch2.Fetch
import com.tonyodev.fetch2.FetchListener
import com.tonyodev.fetch2.R.drawable
import com.tonyodev.fetch2.Status
import com.tonyodev.fetch2.util.DEFAULT_NOTIFICATION_TIMEOUT_AFTER_RESET
import com.tonyodev.fetch2core.DownloadBlock
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.Intents
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.R.string
import org.kiwix.kiwixmobile.core.dao.DownloadRoomDao
import org.kiwix.kiwixmobile.core.dao.entities.PauseReason
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.extensions.getCountString
import org.kiwix.kiwixmobile.core.main.CoreMainActivity
import org.kiwix.kiwixmobile.core.utils.ACTIVE_DOWNLOAD_GROUP_KEY
import org.kiwix.kiwixmobile.core.utils.COMPLETED_DOWNLOAD_GROUP_KEY
import org.kiwix.kiwixmobile.core.utils.DOWNLOAD_NOTIFICATION_CHANNEL_ID
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.zim_manager.ConnectivityObserver
import org.kiwix.kiwixmobile.core.zim_manager.NetworkState
import javax.inject.Inject

const val THIRTY_TREE = 33
const val DOWNLOAD_SERVICE_NOTIFICATION_ID = 1
const val DOWNLOAD_TIMEOUT_RESUME_INTENT = "downloadTimeoutResumeIntent"
const val BACKGROUND_DOWNLOAD_LIMIT_REACH_ACTION = "backgroundDownloadLimitReachAction"
const val DOWNLOAD_TIMEOUT_LIMIT_REACH_NOTIFICATION_ID = 2
const val ACTIVE_DOWNLOAD_NOTIFICATION_GROUP_ID = 0
const val DOWNLOADED_NOTIFICATION_GROUP_SUMMARY_ID = 4
const val DOWNLOAD_TIMEOUT_NOTIFICATION_YES_REQUEST_CODE = 2001
const val DOWNLOAD_TIMEOUT_NOTIFICATION_NO_REQUEST_CODE = 2002

private val NETWORK_RELATED_ERRORS = setOf(
  Error.NO_NETWORK_CONNECTION,
  Error.CONNECTION_TIMED_OUT,
  Error.UNKNOWN_HOST
)

@AndroidEntryPoint
class DownloadMonitorService : Service() {
  private val taskFlow = MutableSharedFlow<suspend () -> Unit>(extraBufferCapacity = Int.MAX_VALUE)
  private var isNetworkAvailable = true

  @Inject
  @IoDispatcher
  lateinit var ioDispatcher: CoroutineDispatcher

  private var updaterJob: Job? = null
  private var scope: CoroutineScope? = null
  private val notificationManager: NotificationManager by lazy {
    getSystemService(NOTIFICATION_SERVICE) as NotificationManager
  }

  @Inject
  lateinit var fetch: Fetch

  @Inject
  lateinit var fetchDownloadNotificationManager: FetchDownloadNotificationManager

  @Inject
  lateinit var downloadRoomDao: DownloadRoomDao

  @Inject
  lateinit var connectivityObserver: ConnectivityObserver

  @Inject
  lateinit var kiwixDataStore: KiwixDataStore
  private var networkStateJob: Job? = null

  /**
   * Resumes all downloads that were paused due to network loss.
   *
   * Downloads in [PauseReason.NETWORK] state were explicitly paused by us in [onLost].
   * We resume them here and reset their [PauseReason] to [PauseReason.NONE].
   */
  private fun resumeQueuedDownloadsOnNetworkAvailable() {
    taskFlow.tryEmit {
      // Resume downloads we explicitly paused in onLost.
      downloadRoomDao.getDownloadsPausedByNetwork().forEach { entity ->
        fetch.resume(entity.downloadId.toInt())
        downloadRoomDao.updateDownloadItem(
          entity.copy(pauseReason = PauseReason.NONE, status = Status.QUEUED)
        )
      }
      // Retry downloads that Fetch moved to FAILED before onLost could pause them
      fetch.getDownloadsWithStatus(Status.FAILED) { failed ->
        failed
          .filter { it.error in NETWORK_RELATED_ERRORS }
          .forEach { fetch.retry(it.id) }
      }
    }
  }

  private fun onNetworkLost() {
    isNetworkAvailable = false
    taskFlow.tryEmit {
      fetch.getDownloadsWithStatus(Status.DOWNLOADING) { activeDownloads ->
        activeDownloads.forEach { download ->
          taskFlow.tryEmit {
            downloadRoomDao.getEntityForDownloadId(download.id.toLong())?.let {
              downloadRoomDao.updateDownloadItem(
                it.copy(pauseReason = PauseReason.NETWORK, status = Status.PAUSED)
              )
            }
          }

          // Explicitly pause to notify Fetch that there is no connection to avoid network-related errors.
          fetch.pause(download.id)
        }
      }
    }
  }

  override fun onCreate() {
    super.onCreate()
    scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    fetch.addListener(fetchListener, true)
    setupUpdater()
    startForegroundService()
    registerNetworkCallback()
    isDownloadMonitorServiceRunning = true
  }

  private fun registerNetworkCallback() {
    connectivityObserver.register()
    networkStateJob = scope?.launch {
      connectivityObserver.networkStates.collectLatest { state ->
        when (state) {
          NetworkState.CONNECTED -> {
            isNetworkAvailable = true
            resumeQueuedDownloadsOnNetworkAvailable()
          }

          NetworkState.NOT_CONNECTED,
          NetworkState.AIRPLANE_MODE -> onNetworkLost()
        }
      }
    }
  }

  private fun unregisterNetworkCallback() {
    connectivityObserver.unregister()
    networkStateJob?.cancel()
  }

  private fun setupUpdater() {
    updaterJob = scope?.launch {
      taskFlow.collect { task ->
        runCatching {
          task.invoke()
        }.onFailure { it.printStackTrace() }
      }
    }
  }

  override fun onDestroy() {
    updaterJob?.cancel()
    scope?.cancel()
    scope = null
    unregisterNetworkCallback()
    fetch.removeListener(fetchListener)
    isDownloadMonitorServiceRunning = false
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == STOP_DOWNLOAD_SERVICE) {
      stopForegroundServiceForDownloads()
    }
    return START_STICKY
  }

  /**
   * Called when the foreground service is about to reach its timeout limit.
   *
   * Starting from Android 15, foreground services can run for only 6 hours per day
   * while running in the background, unless the user explicitly opens the app
   * again, which resets this timer.
   *
   * To prevent the system from killing the service and throwing
   * `ForegroundServiceDidNotStopInTimeException`, we proactively stop the
   * download service here. When the user returns to the app, the download
   * process will resume automatically.
   *
   * More details: https://developer.android.com/develop/background-work/services/fgs/timeout
   */
  override fun onTimeout(startId: Int, fgsType: Int) {
    // We have to use runBlocking otherwise it will call `super.onTimeout` immediately
    // and our service will not properly stop.
    runBlocking {
      showDownloadBackgroundLimitReachNotification()
    }
    super.onTimeout(startId, fgsType)
  }

  /**
   * Shows a notification when the download background limit is reached.
   *
   * The notification contains two buttons: "Yes" and "No".
   * - Tapping "Yes" launches the app, which resets the 6-hour background limit.
   * - Tapping "No" simply dismisses the notification. The user can still open
   *   the app later to resume the download.
   *
   * This method also dismisses any ongoing or paused download notifications,
   * because once this limit is reached, the user can no longer resume downloads
   * from notifications. Keeping those notifications visible can be confusing.
   */
  private suspend fun showDownloadBackgroundLimitReachNotification() {
    val ongoingDownloads = runCatching {
      // Separate runCatching so that it does not block the remaining operations.
      // Such as showing the timeout notification and stopping the service.
      downloadRoomDao.getOngoingDownloads()
    }.getOrElse {
      it.printStackTrace()
      emptyList()
    }
    ongoingDownloads.forEach { downloadModel ->
      // Remove all ongoing notification along with paused notifications.
      // Also, pause the ongoing downloads.
      runCatching {
        if (!downloadModel.isPaused) {
          fetch.pause(downloadModel.downloadId.toInt())
          updatePauseReasonInDatabase(downloadModel.downloadId)
        }
        notificationManager.cancel(downloadModel.downloadId.toInt())
      }.onFailure { it.printStackTrace() }
    }
    runCatching {
      notificationManager.notify(
        DOWNLOAD_TIMEOUT_LIMIT_REACH_NOTIFICATION_ID,
        buildTimeoutNotification()
      )
    }.onFailure { it.printStackTrace() }
    stopForegroundServiceForDownloads()
  }

  /**
   * Updates the pause reason of a download in the database.
   *
   * This marks the download as paused due to the service (i.e., Android's background
   * timeout limit). By storing this information, we can later identify and automatically
   * resume only those downloads when the app returns to the foreground.
   */
  private suspend fun updatePauseReasonInDatabase(downloadId: Long) {
    withContext(ioDispatcher) {
      // Update the download entity in database so that we can resume all downloads
      // once app become visible in foreground
      downloadRoomDao.getEntityForDownloadId(downloadId)?.let { downloadRoomEntity ->
        downloadRoomDao.updateDownloadItem(
          downloadRoomEntity.copy(pauseReason = PauseReason.SERVICE, status = Status.PAUSED)
        )
      }
    }
  }

  private suspend fun buildTimeoutNotification(): Notification {
    val yesIntent = Intents.internal(CoreMainActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      // on clicking on yes button it will open the "Download" screen.
      // For custom apps, it will simply open the app, and the rest custom reader screen
      // automatically handles it.
      putExtra(DOWNLOAD_TIMEOUT_RESUME_INTENT, true)
    }
    val yesPendingIntent = PendingIntent.getActivity(
      this,
      DOWNLOAD_TIMEOUT_NOTIFICATION_YES_REQUEST_CODE,
      yesIntent,
      FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT
    )

    val noIntent = Intent(this, DownloadTimeoutDismissReceiver::class.java).apply {
      action = BACKGROUND_DOWNLOAD_LIMIT_REACH_ACTION
    }
    val noPendingIntent = PendingIntent.getBroadcast(
      this,
      DOWNLOAD_TIMEOUT_NOTIFICATION_NO_REQUEST_CODE,
      noIntent,
      FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT
    )

    return NotificationCompat.Builder(this, DOWNLOAD_NOTIFICATION_CHANNEL_ID)
      .setPriority(NotificationManager.IMPORTANCE_DEFAULT)
      .setSmallIcon(android.R.drawable.stat_sys_warning)
      .setContentTitle(kiwixDataStore.appName.first())
      .setContentText(getString(R.string.download_timeout_resume_message))
      .setAutoCancel(true)
      .setOngoing(false)
      .setOnlyAlertOnce(true)
      .addAction(
        drawable.fetch_notification_resume,
        getString(R.string.yes),
        yesPendingIntent
      )
      .addAction(
        drawable.fetch_notification_cancel,
        getString(R.string.no),
        noPendingIntent
      )
      .build()
  }

  private fun startForegroundService() {
    scope?.launch {
      fetchDownloadNotificationManager.createNotificationChannels(
        this@DownloadMonitorService,
        notificationManager
      )
      runCatching {
        startForeground(DOWNLOAD_SERVICE_NOTIFICATION_ID, buildForegroundNotification())
      }.onFailure {
        if (it is CancellationException) throw it
        it.printStackTrace()
        showDownloadBackgroundLimitReachNotification()
        return@launch
      }
      startPausedDownloadsDueToAndroidServiceLimitation()
    }
  }

  private suspend fun buildForegroundNotification(): Notification =
    NotificationCompat.Builder(this, DOWNLOAD_NOTIFICATION_CHANNEL_ID)
      .setContentTitle(kiwixDataStore.appName.first())
      .setContentText(getString(string.download_notification_channel_description))
      .setSmallIcon(android.R.drawable.stat_sys_download)
      .setGroup(ACTIVE_DOWNLOAD_GROUP_KEY)
      .setGroupSummary(true)
      .setOnlyAlertOnce(true)
      .setWhen(System.currentTimeMillis())
      .build()

  /**
   * Resumes all downloads that were previously paused by the service due to Android's
   * background timeout limitation.
   *
   * This method:
   * 1. Fetches all downloads marked with `PauseReason.SERVICE`.
   * 2. Resumes each download using Fetch.
   * 3. Resets their `pauseReason` to `NONE` and updates the status to `QUEUED`
   *    so they can continue downloading normally.
   */
  private suspend fun startPausedDownloadsDueToAndroidServiceLimitation() {
    downloadRoomDao.getDownloadsPausedByService()
      .forEach {
        fetch.resume(it.downloadId.toInt())
        // Reset the PauseReason.
        downloadRoomDao.getEntityForDownloadId(it.downloadId)?.let { downloadRoomEntity ->
          downloadRoomDao.updateDownloadItem(
            downloadRoomEntity.copy(pauseReason = PauseReason.NONE, status = Status.QUEUED)
          )
        }
      }
  }

  private val fetchListener = object : FetchListener {
    override fun onAdded(download: Download) {
      // Do nothing
    }

    override fun onCancelled(download: Download) {
      delete(download)
    }

    override fun onCompleted(download: Download) {
      update(download, true)
    }

    override fun onDeleted(download: Download) {
      delete(download)
    }

    override fun onDownloadBlockUpdated(
      download: Download,
      downloadBlock: DownloadBlock,
      totalBlocks: Int
    ) {
      update(download)
    }

    override fun onError(download: Download, error: Error, throwable: Throwable?) {
      val isInternetConnectionError = error in NETWORK_RELATED_ERRORS
      if (isInternetConnectionError && !isNetworkAvailable) {
        showDownloadPauseNotification(download, true)
      }
      update(download, !isInternetConnectionError)
    }

    override fun onPaused(download: Download) {
      update(download)
    }

    override fun onProgress(
      download: Download,
      etaInMilliSeconds: Long,
      downloadedBytesPerSecond: Long
    ) {
      update(download)
    }

    override fun onQueued(download: Download, waitingOnNetwork: Boolean) {
      if (waitingOnNetwork && !isNetworkAvailable) {
        showDownloadPauseNotification(download, true)
      }
      update(download)
    }

    override fun onRemoved(download: Download) {
      delete(download)
    }

    override fun onResumed(download: Download) {
      // Don't download if no internet connection is available.
      if (!isNetworkAvailable) {
        taskFlow.tryEmit {
          downloadRoomDao.getEntityForDownloadId(download.id.toLong())?.let {
            downloadRoomDao.updateDownloadItem(
              it.copy(pauseReason = PauseReason.NETWORK, status = Status.PAUSED)
            )
          }
        }
        fetch.pause(download.id)
        return
      }
      update(download)
    }

    override fun onStarted(
      download: Download,
      downloadBlocks: List<DownloadBlock>,
      totalBlocks: Int
    ) {
      update(download)
    }

    override fun onWaitingNetwork(download: Download) {
      if (!isNetworkAvailable) {
        showDownloadPauseNotification(download, true)
      }
      update(download)
    }

    private fun update(
      download: Download,
      updateForeGroundService: Boolean = false
    ) {
      taskFlow.tryEmit {
        downloadRoomDao.update(download)
        if (download.status == Status.COMPLETED) {
          downloadRoomDao.getEntityForDownloadId(download.id.toLong())?.let {
            showDownloadCompletedNotification(download)
            kiwixDataStore.setRateAppDownloadCompleted()
            // to move these downloads in LibkiwixBookOnDisk.
            @Suppress("IgnoredReturnValue")
            downloadRoomDao.downloads().first()
          }
        }

        if (download.isPaused()) {
          // Checks if pause reason is NETWORK or User initiated
          val isOffline =
            downloadRoomDao.getEntityForDownloadId(download.id.toLong())?.pauseReason == PauseReason.NETWORK
          showDownloadPauseNotification(download, isOffline)
        }

        if (updateForeGroundService) {
          stopForegroundServiceIfNoActiveDownloads(fetch)
        }
      }
    }

    private fun delete(download: Download) {
      taskFlow.tryEmit {
        downloadRoomDao.delete(download)
        stopForegroundServiceIfNoActiveDownloads(fetch)
      }
    }

    private fun showDownloadPauseNotification(download: Download, isOffline: Boolean) {
      taskFlow.tryEmit {
        fetchDownloadNotificationManager.showDownloadPauseNotification(
          fetch,
          download,
          isOffline = isOffline
        )
      }
    }
  }

  private fun stopForegroundServiceIfNoActiveDownloads(fetch: Fetch) {
    taskFlow.tryEmit {
      fetch.getDownloadsWithStatus(
        listOf(Status.NONE, Status.ADDED, Status.QUEUED, Status.DOWNLOADING, Status.PAUSED)
      ) { activeDownloads ->
        if (activeDownloads.isEmpty()) {
          stopForegroundServiceForDownloads()
        }
      }
    }
  }

  private fun showDownloadCompletedNotification(download: Download) {
    val downloadTitle = fetchDownloadNotificationManager.getDownloadNotificationTitle(download)
    val notificationTitle =
      downloadRoomDao.getEntityForFileName(downloadTitle)?.title
        ?: download.file
    val openActionPendingIntent = fetchDownloadNotificationManager.getOpenActionPendingIntent(
      this,
      downloadTitle,
      download.id + THIRTY_TREE
    )
    val notificationBuilder = NotificationCompat.Builder(this, DOWNLOAD_NOTIFICATION_CHANNEL_ID)
    notificationBuilder.setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .setSmallIcon(android.R.drawable.stat_sys_download_done)
      .setContentTitle(notificationTitle)
      .setContentText(getString(string.complete))
      .setOngoing(false)
      .setGroup(COMPLETED_DOWNLOAD_GROUP_KEY)
      .setGroupSummary(false)
      .setProgress(ZERO, ZERO, false)
      .setTimeoutAfter(DEFAULT_NOTIFICATION_TIMEOUT_AFTER_RESET)
      .setAutoCancel(true)
      .setContentIntent(openActionPendingIntent)
      .addAction(
        android.R.drawable.ic_menu_send,
        getString(R.string.open),
        openActionPendingIntent
      )
    // Assigning a new ID to the notification because the same ID is used for the foreground
    // notification. If we use the same ID, changing the foreground notification for another
    // ongoing download cancels the previous notification for that id, preventing the download
    // complete notification from being displayed.
    val downloadCompleteNotificationId = download.id + THIRTY_TREE
    // Cancel the complete download notification if already shown due to the application's
    // lifecycle fetch. See #4237 for more details.
    notificationManager.cancel(download.id - THIRTY_TREE)
    // Cancel the fetch related any notification if present.
    notificationManager.cancel(download.id)
    notificationManager.notify(downloadCompleteNotificationId, notificationBuilder.build())
    updateCompletedDownloadsGroupSummary(downloadCompleteNotificationId, notificationTitle)
  }

  /**
   * Builds/refreshes the summary notification for the completed-downloads group from whatever
   * completed notifications are currently posted, so it never drifts from what's on screen.
   *
   * [justPostedId]/[justPostedTitle] are unioned in explicitly because `notify()` is an async
   * call into the system process - re-querying [NotificationManager.getActiveNotifications]
   * immediately afterwards is not guaranteed to already reflect the notification we just posted.
   */
  private fun updateCompletedDownloadsGroupSummary(justPostedId: Int, justPostedTitle: String) {
    val existingCompletedNotifications = notificationManager.activeNotifications.filter {
      it.id != DOWNLOADED_NOTIFICATION_GROUP_SUMMARY_ID &&
        it.id != justPostedId &&
        it.notification.group == COMPLETED_DOWNLOAD_GROUP_KEY
    }
    val completedNotificationTitles = (
      existingCompletedNotifications.associate {
        it.id to it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
      } + (justPostedId to justPostedTitle)
    ).values.filterNotNull()
    if (completedNotificationTitles.isEmpty()) return
    val style = NotificationCompat.InboxStyle()
    completedNotificationTitles.forEach(style::addLine)
    val summaryNotification = NotificationCompat.Builder(this, DOWNLOAD_NOTIFICATION_CHANNEL_ID)
      .setSmallIcon(android.R.drawable.stat_sys_download_done)
      .setContentTitle(
        resources.getCountString(
          R.string.downloaded_files_count_singular,
          R.string.downloaded_files_count_plural,
          completedNotificationTitles.size
        )
      )
      .setStyle(style)
      .setGroup(COMPLETED_DOWNLOAD_GROUP_KEY)
      .setGroupSummary(true)
      .setOnlyAlertOnce(true)
      .setAutoCancel(true)
      .build()
    notificationManager.notify(DOWNLOADED_NOTIFICATION_GROUP_SUMMARY_ID, summaryNotification)
    // Combine the existing notification into single notification group.
    existingCompletedNotifications.forEach {
      notificationManager.notify(it.id, it.notification)
    }
  }

  /**
   * Each step is wrapped in its own [runCatching] rather than one block around all three,
   * so a failure in an earlier, less critical step (e.g. cancelling the notification) can't
   * skip a later, more critical one. [stopSelf] in particular must still run even if the
   * others fail, otherwise the service keeps running past its timeout and the system kills
   * it with `ForegroundServiceDidNotStopInTimeException`.
   */
  private fun stopForegroundServiceForDownloads() {
    runCatching {
      notificationManager.cancel(ACTIVE_DOWNLOAD_NOTIFICATION_GROUP_ID)
    }.onFailure { it.printStackTrace() }
    runCatching {
      stopForeground(STOP_FOREGROUND_REMOVE)
    }.onFailure { it.printStackTrace() }
    runCatching {
      stopSelf()
    }.onFailure { it.printStackTrace() }
  }

  companion object {
    const val STOP_DOWNLOAD_SERVICE = "stop_download_service"

    @JvmField var isDownloadMonitorServiceRunning = false
  }
}
