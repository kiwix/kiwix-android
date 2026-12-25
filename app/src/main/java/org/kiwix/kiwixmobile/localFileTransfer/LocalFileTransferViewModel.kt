/*
 * Kiwix Android
 * Copyright (c) 2025 Kiwix <android.kiwix.org>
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

package org.kiwix.kiwixmobile.localFileTransfer

import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.ACCESS_LOCAL_NETWORK
import android.Manifest.permission.NEARBY_WIFI_DEVICES
import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.content.Context
import android.location.LocationManager
import android.net.Uri
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pDeviceList
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.dao.LibkiwixBookOnDisk
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.utils.KiwixPermissionChecker
import org.kiwix.kiwixmobile.core.utils.dialog.AlertDialogShower
import org.kiwix.kiwixmobile.core.utils.files.Log
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.BooksOnDiskListItem.BookOnDisk
import org.kiwix.kiwixmobile.localFileTransfer.UiEvent.NavigateBack
import org.kiwix.kiwixmobile.localFileTransfer.UiEvent.RequestPermission
import org.kiwix.kiwixmobile.localFileTransfer.UiEvent.ShowDialog
import org.kiwix.kiwixmobile.localFileTransfer.WifiDirectManager.Companion.getDeviceStatus
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject

data class LocalFileTransferUiState(
  val deviceName: String = "",
  val connectedDeviceName: String = "",
  val isReceiver: Boolean = false,
  val isPeerSearching: Boolean = false,
  val peers: List<WifiP2pDevice> = emptyList(),
  val transferFiles: List<FileItem> = emptyList(),
  val availableBooks: List<BookOnDisk> = emptyList(),
  val isWritePermissionRequired: Boolean = false
)

@HiltViewModel
class LocalFileTransferViewModel @Inject constructor(
  private val wifiDirectManager: WifiDirectManager,
  private val locationManager: LocationManager,
  private val permissionChecker: KiwixPermissionChecker,
  private val libkiwixBookOnDisk: LibkiwixBookOnDisk,
  @param:ApplicationContext private val context: Context,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel(),
  WifiDirectManager.Callbacks {
  private val _uiState = MutableStateFlow(LocalFileTransferUiState())
  val uiState: StateFlow<LocalFileTransferUiState> = _uiState.asStateFlow()

  private val _events = MutableSharedFlow<UiEvent>()
  val events = _events.asSharedFlow()

  private val isAndroid13OrAbove = permissionChecker.isAndroid13orAbove()
  private val isAndroid17OrAbove = permissionChecker.isAndroid17orAbove()
  private var isInitialized = false

  init {
    viewModelScope.launch {
      libkiwixBookOnDisk.books().collect { books ->
        var updatedForManager: List<FileItem>? = null
        _uiState.update { state ->
          val enrichedFiles = enrichWithBookMetadata(state.transferFiles, books)
          if (enrichedFiles != state.transferFiles) {
            updatedForManager = enrichedFiles
          }
          state.copy(availableBooks = books, transferFiles = enrichedFiles)
        }
        updatedForManager?.let { wifiDirectManager.setFilesForTransfer(it) }
      }
    }
    viewModelScope.launch {
      val isRequired = permissionChecker.isWriteExternalStoragePermissionRequired()
      _uiState.update {
        it.copy(isWritePermissionRequired = isRequired)
      }
    }
  }

  fun showDialog(dialog: DialogEvent) {
    viewModelScope.launch {
      _events.emit(ShowDialog(dialog))
    }
  }

  fun initialize(uris: List<Uri>, alertDialogShower: AlertDialogShower) {
    if (isInitialized) {
      wifiDirectManager.setAlertDialogShower(alertDialogShower)
      return
    }
    isInitialized = true
    val files = enrichWithBookMetadata(uris.map { FileItem(it) }, _uiState.value.availableBooks)
    val isReceiver = files.isEmpty()

    _uiState.update {
      it.copy(transferFiles = files, isReceiver = isReceiver)
    }

    initializeWifiDirectManager(files, alertDialogShower)
  }

  fun onTabSelected(isReceiver: Boolean) {
    _uiState.update { it.copy(isReceiver = isReceiver) }
    wifiDirectManager.setTransferMode(isReceiver)
  }

  fun onBooksSelected(selectedBooks: List<BookOnDisk>) {
    viewModelScope.launch {
      val fileItems = withContext(ioDispatcher) {
        selectedBooks.mapNotNull { bookOnDisk ->
          val uri = bookOnDisk.zimReaderSource.getUri(context) ?: return@mapNotNull null
          val fileName = extractFileName(bookOnDisk.zimReaderSource.toDatabase())
            .ifBlank { extractFileName(WifiDirectManager.getFileName(uri)) }
          FileItem(
            fileUri = uri,
            fileName = fileName,
            totalBytes = bookOnDisk.book.size.toLongOrNull() ?: 0L,
            bookTitle = bookOnDisk.book.title,
            bookDescription = bookOnDisk.book.description.orEmpty(),
            bookFavicon = bookOnDisk.book.favicon
          )
        }
      }
      _uiState.update {
        it.copy(
          transferFiles = fileItems,
          isReceiver = if (fileItems.isNotEmpty()) false else it.isReceiver
        )
      }
      wifiDirectManager.updateFilesForTransfer(fileItems)
    }
  }

  fun onCancelTransfer() {
    wifiDirectManager.cancelTransfer()
    _uiState.update { state ->
      val resetFiles = if (state.isReceiver) {
        emptyList()
      } else {
        state.transferFiles.map {
          it.copy(
            fileStatus = FileItem.FileStatus.TO_BE_SENT,
            progress = 0,
            transferredBytes = 0L
          )
        }
      }
      state.copy(connectedDeviceName = "", transferFiles = resetFiles)
    }
  }

  private fun enrichWithBookMetadata(
    files: List<FileItem>,
    books: List<BookOnDisk>
  ): List<FileItem> {
    if (files.isEmpty() || books.isEmpty()) return files
    val booksByFileName = books.associateBy { bookOnDisk ->
      extractFileName(bookOnDisk.zimReaderSource.toDatabase())
    }
    return files.map { item ->
      if (item.bookTitle.isNotBlank()) {
        item
      } else {
        val matched = booksByFileName[extractFileName(item.fileName)]
        if (matched != null) {
          item.copy(
            totalBytes = item.totalBytes.takeIf { it > 0L }
              ?: matched.book.size.toLongOrNull()
              ?: 0L,
            bookTitle = matched.book.title,
            bookDescription = matched.book.description.orEmpty(),
            bookFavicon = matched.book.favicon
          )
        } else {
          item
        }
      }
    }
  }

  private fun extractFileName(rawPath: String): String =
    runCatching {
      URLDecoder.decode(rawPath, StandardCharsets.UTF_8.name())
    }.getOrDefault(rawPath).substringAfterLast('/')

  private fun initializeWifiDirectManager(
    filesForTransfer: List<FileItem>,
    alertDialogShower: AlertDialogShower
  ) {
    wifiDirectManager.apply {
      callbacks = this@LocalFileTransferViewModel
      setLifeCycleScope(viewModelScope)
      startWifiDirectManager(filesForTransfer)
      setAlertDialogShower(alertDialogShower)
    }
  }

  fun onSearchMenuClicked() {
    viewModelScope.launch {
      if (checkDiscoveryPreconditions()) {
        showPeerDiscoveryProgressBar()
        wifiDirectManager.discoverPeerDevices()
      }
    }
  }

  @Suppress("ReturnCount")
  private suspend fun checkDiscoveryPreconditions(): Boolean {
    if (!checkFineLocationOrWifiPermission()) {
      Log.d(TAG, "Location or wifi permission not granted")
      return false
    }

    if (!checkExternalStorageWritePermission()) {
      Log.d(TAG, "Storage permission not granted")
      return false
    }

    if (!wifiDirectManager.isWifiP2pEnabled) {
      Log.d(TAG, "wifi p2p is not enabled")
      requestEnableWifiP2pServices()
      return false
    }

    if (permissionChecker.isAndroid8OrAbove() && !isLocationServiceEnabled) {
      Log.d(TAG, "location service is not enabled")
      requestEnableLocationServices()
      return false
    }
    return true
  }

  // Setup UI for searching peers
  private fun showPeerDiscoveryProgressBar() {
    _uiState.update { it.copy(isPeerSearching = true) }
  }

  val isLocationServiceEnabled: Boolean
    get() =
      if (isAndroid13OrAbove) {
        true
      } else {
        isProviderEnabled(LocationManager.GPS_PROVIDER) ||
          isProviderEnabled(LocationManager.NETWORK_PROVIDER)
      }

  private fun isProviderEnabled(locationProvider: String): Boolean =
    runCatching {
      locationManager.isProviderEnabled(locationProvider)
    }.onFailure {
      it.printStackTrace()
    }.getOrDefault(false)

  private fun requestEnableWifiP2pServices() {
    showDialog(DialogEvent.ShowEnableWifiP2p)
  }

  private fun requestEnableLocationServices() {
    showDialog(DialogEvent.ShowEnableLocationServices)
  }

  fun onPermissionGranted() {
    onSearchMenuClicked()
  }

  private suspend fun checkFineLocationOrWifiPermission(): Boolean {
    val hasLocalPermission = if (isAndroid17OrAbove) {
      // On Android 17, WifiP2pManager's discovery APIs still gate on NEARBY_WIFI_DEVICES even
      // though ACCESS_LOCAL_NETWORK is the permission now shown under "Nearby devices" - both
      // need to be granted, so they're requested together.
      permissionChecker.hasAccessLocalNetworkPermission() &&
        permissionChecker.hasNearbyWifiPermission()
    } else if (isAndroid13OrAbove) {
      permissionChecker.hasNearbyWifiPermission()
    } else {
      permissionChecker.hasFineLocationPermission()
    }
    if (!hasLocalPermission) {
      requestPermission(locationPermission)
    }
    return hasLocalPermission
  }

  private suspend fun checkExternalStorageWritePermission(): Boolean {
    val isGranted = permissionChecker.hasWriteExternalStoragePermission()
    if (!isGranted) {
      requestPermission(listOf(WRITE_EXTERNAL_STORAGE))
    }
    return isGranted
  }

  private suspend fun requestPermission(permissions: List<String>) {
    _events.emit(RequestPermission(permissions))
  }

  fun onPermissionRationaleRequired(permissions: List<String>) {
    val dialog = when {
      // Both sit in Android's "Nearby devices" permission group, so share the same rationale.
      permissions.any { it == ACCESS_LOCAL_NETWORK || it == NEARBY_WIFI_DEVICES } ->
        DialogEvent.ShowNearbyWifiRationale

      permissions.contains(ACCESS_FINE_LOCATION) -> DialogEvent.ShowLocationRationale
      permissions.contains(WRITE_EXTERNAL_STORAGE) -> DialogEvent.ShowStorageRationale
      else -> null
    }
    dialog?.let { showDialog(it) }
  }

  fun onDeviceSelected(device: WifiP2pDevice) {
    wifiDirectManager.sendToDevice(device)
  }

  override fun onUserDeviceDetailsAvailable(userDevice: WifiP2pDevice?) {
    if (userDevice != null) {
      _uiState.update { it.copy(deviceName = userDevice.deviceName) }
      Log.d(TAG, getDeviceStatus(userDevice.status))
    }
  }

  override fun onConnectionToPeersLost() {
    _uiState.update {
      it.copy(peers = emptyList(), connectedDeviceName = "", isPeerSearching = false)
    }
  }

  override fun updateListOfAvailablePeers(peers: WifiP2pDeviceList) {
    val deviceList: List<WifiP2pDevice> = ArrayList<WifiP2pDevice>(peers.deviceList)
    _uiState.update { it.copy(isPeerSearching = false, peers = deviceList) }
    if (deviceList.isEmpty()) {
      Log.d(TAG, "No devices found")
    }
  }

  override fun onConnectedToPeer(deviceName: String) {
    _uiState.update { it.copy(connectedDeviceName = deviceName) }
  }

  override fun onFilesForTransferAvailable(filesForTransfer: List<FileItem>) {
    _uiState.update { it.copy(transferFiles = filesForTransfer) }
  }

  override fun onFileStatusChanged(itemIndex: Int, fileStatus: FileItem.FileStatus) {
    _uiState.update { state ->
      val updatedFiles = state.transferFiles.mapIndexed { index, item ->
        if (index == itemIndex) {
          item.copy(
            fileStatus = fileStatus,
            progress = if (fileStatus == FileItem.FileStatus.SENT) MAX_PROGRESS else item.progress
          )
        } else {
          item
        }
      }
      state.copy(transferFiles = updatedFiles)
    }
  }

  override fun onFileProgressChanged(itemIndex: Int, transferredBytes: Long, totalBytes: Long) {
    val percent = if (totalBytes > 0L) {
      (transferredBytes * MAX_PROGRESS / totalBytes).toInt().coerceIn(0, MAX_PROGRESS)
    } else {
      0
    }
    _uiState.update { state ->
      val updatedFiles = state.transferFiles.mapIndexed { index, item ->
        if (index == itemIndex) {
          item.copy(
            progress = percent,
            transferredBytes = transferredBytes,
            totalBytes = totalBytes.takeIf { it > 0L } ?: item.totalBytes
          )
        } else {
          item
        }
      }
      state.copy(transferFiles = updatedFiles)
    }
  }

  override fun onFileTransferComplete(wereAllFilesTransferred: Boolean) {
    if (!wereAllFilesTransferred && _uiState.value.transferFiles.isEmpty()) {
      viewModelScope.launch {
        _events.emit(NavigateBack)
      }
    }
  }

  val locationPermission = if (isAndroid17OrAbove) {
    listOf(ACCESS_LOCAL_NETWORK, NEARBY_WIFI_DEVICES)
  } else if (isAndroid13OrAbove) {
    listOf(NEARBY_WIFI_DEVICES)
  } else {
    listOf(ACCESS_FINE_LOCATION)
  }

  override fun onCleared() {
    wifiDirectManager.stopWifiDirectManager()
    wifiDirectManager.callbacks = null
  }

  @VisibleForTesting
  fun onClearedExposed() {
    onCleared()
  }

  companion object {
    const val TAG = "LocalFileTransfer"
    private const val MAX_PROGRESS = 100
  }
}

sealed class DialogEvent {
  object ShowNearbyWifiRationale : DialogEvent()
  object ShowLocationRationale : DialogEvent()
  object ShowStorageRationale : DialogEvent()
  object ShowEnableWifiP2p : DialogEvent()
  object ShowEnableLocationServices : DialogEvent()
}

sealed class UiEvent {
  data class RequestPermission(val permissions: List<String>) : UiEvent()
  object NavigateBack : UiEvent()
  data class ShowDialog(val dialog: DialogEvent) : UiEvent()
}
