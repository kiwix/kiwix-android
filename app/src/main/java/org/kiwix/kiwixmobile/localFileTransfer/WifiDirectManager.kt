/*
 * Kiwix Android
 * Copyright (c) 2019 Kiwix <android.kiwix.org>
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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Context.RECEIVER_NOT_EXPORTED
import android.content.IntentFilter
import android.net.Uri
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.WifiP2pManager.ActionListener
import android.net.wifi.p2p.WifiP2pManager.Channel
import android.net.wifi.p2p.WifiP2pManager.ChannelListener
import android.net.wifi.p2p.WifiP2pManager.ConnectionInfoListener
import android.net.wifi.p2p.WifiP2pManager.PeerListListener
import android.os.Build
import android.os.Build.VERSION
import android.os.Build.VERSION_CODES
import android.os.Looper.getMainLooper
import android.widget.Toast
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.di.MainDispatcher
import org.kiwix.kiwixmobile.core.extensions.toast
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.utils.dialog.AlertDialogShower
import org.kiwix.kiwixmobile.core.utils.dialog.KiwixDialog.FileTransferConfirmation
import org.kiwix.kiwixmobile.core.utils.files.Log
import org.kiwix.kiwixmobile.localFileTransfer.FileItem.FileStatus
import org.kiwix.kiwixmobile.localFileTransfer.KiwixWifiP2pBroadcastReceiver.P2pEventListener
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import javax.inject.Inject

/**
 * Manager for the Wifi-P2p API, used in the local file transfer module
 */
@SuppressWarnings("MissingPermission", "ProtectedMemberInFinalClass")
class WifiDirectManager @Inject constructor(
  @param:ApplicationContext private val context: Context,
  private val kiwixDataStore: KiwixDataStore,
  private val manager: WifiP2pManager?,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
  @param:MainDispatcher private val mainDispatcher: MainCoroutineDispatcher
) : ChannelListener, PeerListListener, ConnectionInfoListener, P2pEventListener {
  var callbacks: Callbacks? = null

  // Helper methods
  // Variables related to the WiFi P2P API
  // Whether WiFi has been enabled or not
  var isWifiP2pEnabled = false
    private set

  // Whether channel has retried connecting previously
  private var shouldRetry = true

  // Interface to the device's underlying wifi-p2p framework
  private var channel: Channel? = null

  // For receiving the broadcasts given by above filter
  private lateinit var receiver: BroadcastReceiver
  private lateinit var filesForTransfer: List<FileItem>

  // Whether the device is the file sender or not
  private var isFileSender = false

  private var hasSenderStartedConnection = false
  private var isHandshakeInProgress = false
  private var activeTransferJob: Job? = null
  private lateinit var lifecycleCoroutineScope: CoroutineScope
  private lateinit var alertDialogShower: AlertDialogShower

  fun setAlertDialogShower(alertDialogShower: AlertDialogShower) {
    this.alertDialogShower = alertDialogShower
  }

  fun setLifeCycleScope(coroutineScope: CoroutineScope) {
    lifecycleCoroutineScope = coroutineScope
  }

  // Initialisations for using the WiFi P2P API
  fun startWifiDirectManager(filesForTransfer: List<FileItem>) {
    this.filesForTransfer = filesForTransfer
    isFileSender = filesForTransfer.isNotEmpty()
    channel = manager?.initialize(context, getMainLooper(), null)
    registerWifiDirectBroadcastReceiver()
  }

  fun updateFilesForTransfer(filesForTransfer: List<FileItem>) {
    this.filesForTransfer = filesForTransfer
    isFileSender = filesForTransfer.isNotEmpty()
    hasSenderStartedConnection = false
  }

  fun setTransferMode(isReceiver: Boolean) {
    isFileSender = !isReceiver && filesForTransfer.isNotEmpty()
    hasSenderStartedConnection = false
  }

  private fun registerWifiDirectBroadcastReceiver() {
    receiver = KiwixWifiP2pBroadcastReceiver(this)

    // For specifying broadcasts (of the P2P API) that the module needs to respond to
    val intentFilter = IntentFilter()
    intentFilter.apply {
      addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
      addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
      addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
      addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      context.registerReceiver(receiver, intentFilter, RECEIVER_NOT_EXPORTED)
    } else {
      context.registerReceiver(receiver, intentFilter)
    }
  }

  private fun unregisterWifiDirectBroadcastReceiver() = context.unregisterReceiver(receiver)

  fun discoverPeerDevices() {
    manager?.discoverPeers(
      channel,
      object : ActionListener {
        override fun onSuccess() {
          context.toast(R.string.discovery_initiated, Toast.LENGTH_SHORT)
        }

        override fun onFailure(reason: Int) {
          Log.d(TAG, "${context.getString(R.string.discovery_failed)}: ${getErrorMessage(reason)}")
          context.toast(R.string.discovery_failed, Toast.LENGTH_SHORT)
        }
      }
    )
  }

  // From KiwixWifiP2pBroadcastReceiver.P2pEventListener callback-interface
  override fun onWifiP2pStateChanged(isEnabled: Boolean) {
    isWifiP2pEnabled = isEnabled
    if (!isWifiP2pEnabled) {
      context.toast(R.string.discovery_needs_wifi, Toast.LENGTH_SHORT)
      callbacks?.onConnectionToPeersLost()
    }
    Log.d(TAG, "WiFi P2P state changed - $isWifiP2pEnabled")
  }

  override fun onPeersChanged() {
    /* List of available peers has changed, so request & use the new list through
     * PeerListListener.requestPeers() callback */
    manager?.requestPeers(channel, this)
    Log.d(TAG, "P2P peers changed")
  }

  override fun onConnectionChanged(isConnected: Boolean) {
    if (isConnected) {
      // Request connection info about the wifi p2p group formed upon connection
      manager?.requestConnectionInfo(channel, this)
    } else {
      // Not connected after connection change -> Disconnected
      isHandshakeInProgress = false
      callbacks?.onConnectionToPeersLost()
    }
  }

  // Update UI with wifi-direct details about the user device
  override fun onDeviceChanged(userDevice: WifiP2pDevice?) {
    callbacks?.onUserDeviceDetailsAvailable(userDevice)
  }

  // From WifiP2pManager.ChannelListener interface
  override fun onChannelDisconnected() {
    // Upon disconnection, retry one more time
    if (shouldRetry) {
      Log.d(TAG, "Channel lost, trying again")
      callbacks?.onConnectionToPeersLost()
      shouldRetry = false
      manager?.initialize(context, getMainLooper(), this)
    } else {
      context.toast(R.string.severe_loss_error, Toast.LENGTH_LONG)
    }
  }

  // From WifiP2pManager.PeerListListener callback-interface
  override fun onPeersAvailable(peers: WifiP2pDeviceList) {
    peers.deviceList.firstOrNull { it.status == WifiP2pDevice.CONNECTED }?.let { connectedPeer ->
      callbacks?.onConnectedToPeer(connectedPeer.deviceName)
    }
    callbacks?.updateListOfAvailablePeers(peers)
  }

  // From WifiP2pManager.ConnectionInfoListener callback-interface
  override fun onConnectionInfoAvailable(groupInfo: WifiP2pInfo) {
    // Devices have successfully connected, and 'info' holds information about the wifi
    // p2p group formed
    performHandshakeWith(groupInfo)
  }

  fun sendToDevice(senderSelectedPeerDevice: WifiP2pDevice) {
    if (hasSenderStartedConnection) return
    if (isFileSender) {
      alertDialogShower.show(
        FileTransferConfirmation(senderSelectedPeerDevice.deviceName),
        { initiatePeerConnection(senderSelectedPeerDevice) }
      )
    } else {
      initiatePeerConnection(senderSelectedPeerDevice)
    }
  }

  private fun initiatePeerConnection(peerDevice: WifiP2pDevice) {
    hasSenderStartedConnection = true
    callbacks?.onConnectedToPeer(peerDevice.deviceName)
    connect(peerDevice)
    context.toast(R.string.performing_handshake, Toast.LENGTH_LONG)
  }

  private fun connect(senderSelectedPeerDevice: WifiP2pDevice) {
    val config =
      WifiP2pConfig().apply {
        deviceAddress = senderSelectedPeerDevice.deviceAddress
        wps.setup = WpsInfo.PBC
      }
    manager?.connect(
      channel,
      config,
      object : ActionListener {
        override fun onSuccess() {
          // UI updated from broadcast receiver
        }

        override fun onFailure(reason: Int) {
          hasSenderStartedConnection = false
          callbacks?.onConnectedToPeer("")
          val errorMessage = getErrorMessage(reason)
          Log.d(TAG, context.getString(R.string.connection_failed) + ": " + errorMessage)
          context.toast(R.string.connection_failed, Toast.LENGTH_LONG)
        }
      }
    )
  }

  private fun performHandshakeWith(groupInfo: WifiP2pInfo) {
    if (isHandshakeInProgress) {
      Log.d(TAG, "Handshake already in progress, ignoring duplicate connection info callback")
      return
    }
    isHandshakeInProgress = true
    Log.d(TAG, "Starting handshake")
    activeTransferJob = lifecycleCoroutineScope.launch {
      try {
        val peerGroupHandshake =
          if (isFileSender) {
            SenderHandShake(this@WifiDirectManager, groupInfo, ioDispatcher)
          } else {
            ReceiverHandShake(this@WifiDirectManager, groupInfo, ioDispatcher)
          }
        val inetAddress = peerGroupHandshake.handshake()
        if (inetAddress != null) {
          startFileTransfer(groupInfo, inetAddress)
        } else {
          Log.d(TAG, "InetAddress is null")
          onFileTransferAsyncTaskComplete(false)
          context.toast(R.string.connection_refused)
        }
      } catch (_: CancellationException) {
        Log.d(TAG, "File transfer cancelled by user")
      } finally {
        isHandshakeInProgress = false
        hasSenderStartedConnection = false
        activeTransferJob = null
      }
    }
  }

  fun cancelTransfer() {
    activeTransferJob?.cancel()
    activeTransferJob = null
    isHandshakeInProgress = false
    hasSenderStartedConnection = false
    manager?.cancelConnect(channel, null)
    manager?.removeGroup(channel, null)
  }

  val totalFilesForTransfer: Int
    get() = filesForTransfer.size

  fun getFilesForTransfer() = filesForTransfer

  fun setFilesForTransfer(fileItems: List<FileItem>) {
    filesForTransfer = fileItems
  }

  suspend fun zimStorageRootPath() = kiwixDataStore.selectedStorage.first() + "/Kiwix/"

  private suspend fun startFileTransfer(groupInfo: WifiP2pInfo, inetAddress: InetAddress) {
    if (groupInfo.groupFormed) {
      if (isFileSender) {
        Log.d(LocalFileTransferViewModel.TAG, "Starting file transfer")
        val fileReceiverDeviceAddress =
          if (groupInfo.isGroupOwner) inetAddress else groupInfo.groupOwnerAddress
        context.toast(R.string.preparing_files, Toast.LENGTH_LONG)
        val senderDevice =
          SenderDevice(context, this, fileReceiverDeviceAddress, ioDispatcher, mainDispatcher)
        val isFileSendSuccessfully = senderDevice.send(filesForTransfer)
        onFileTransferAsyncTaskComplete(isFileSendSuccessfully)
        Log.d(TAG, "SenderDevice completed $isFileSendSuccessfully")
      } else {
        callbacks?.onFilesForTransferAvailable(filesForTransfer)
        val receiverDevice = ReceiverDevice(this, ioDispatcher, mainDispatcher)
        val isReceivedFileSuccessFully = receiverDevice.receive()
        onFileTransferAsyncTaskComplete(isReceivedFileSuccessFully)
        Log.d(TAG, "ReceiverDevice completed $isReceivedFileSuccessFully")
      }
    }
  }

  fun changeStatus(itemIndex: Int, status: FileStatus) {
    callbacks?.onFileStatusChanged(itemIndex, status)
    if (status == FileStatus.ERROR) {
      context.toast(
        context.getString(R.string.error_transferring, filesForTransfer[itemIndex].fileName)
      )
    }
  }

  fun updateProgress(itemIndex: Int, transferredBytes: Long, totalBytes: Long) {
    callbacks?.onFileProgressChanged(itemIndex, transferredBytes, totalBytes)
  }

  fun stopWifiDirectManager() {
    activeTransferJob?.cancel()
    activeTransferJob = null
    if (isFileSender) {
      closeChannel()
    } else {
      disconnect()
    }
    unregisterWifiDirectBroadcastReceiver()
  }

  private fun disconnect() {
    manager?.removeGroup(
      channel,
      object : ActionListener {
        override fun onFailure(reasonCode: Int) {
          Log.d(TAG, "Disconnect failed. Reason: $reasonCode")
          closeChannel()
        }

        override fun onSuccess() {
          Log.d(TAG, "Disconnect successful")
          closeChannel()
        }
      }
    )
  }

  private fun closeChannel() {
    if (VERSION.SDK_INT >= VERSION_CODES.O_MR1) {
      channel?.close()
    }
  }

  fun getErrorMessage(reason: Int): String =
    when (reason) {
      WifiP2pManager.ERROR -> "Internal error"
      WifiP2pManager.BUSY -> "Framework busy, unable to service request"
      WifiP2pManager.P2P_UNSUPPORTED -> "P2P unsupported on this device"
      else -> "Unknown error code - $reason"
    }

  private fun onFileTransferAsyncTaskComplete(wereAllFilesTransferred: Boolean) {
    if (wereAllFilesTransferred) {
      context.toast(R.string.file_transfer_complete, Toast.LENGTH_LONG)
    } else {
      context.toast(R.string.error_during_transfer, Toast.LENGTH_LONG)
    }
    callbacks?.onFileTransferComplete(wereAllFilesTransferred)
  }

  interface Callbacks {
    fun onUserDeviceDetailsAvailable(userDevice: WifiP2pDevice?)
    fun onConnectionToPeersLost()
    fun updateListOfAvailablePeers(peers: WifiP2pDeviceList)
    fun onConnectedToPeer(deviceName: String) = Unit
    fun onFilesForTransferAvailable(filesForTransfer: List<FileItem>)
    fun onFileStatusChanged(itemIndex: Int, fileStatus: FileStatus)
    fun onFileProgressChanged(itemIndex: Int, transferredBytes: Long, totalBytes: Long) = Unit
    fun onFileTransferComplete(wereAllFilesTransferred: Boolean = true)
  }

  companion object {
    private const val TAG = "WifiDirectManager"
    private const val BUFFER_SIZE = 8192
    private const val PROGRESS_EMIT_STEP_BYTES = 128 * 1024L

    @JvmField
    var fileTransferPort = 8008

    @JvmStatic
    @Throws(IOException::class)
    fun copyToOutputStream(
      inputStream: InputStream,
      outputStream: OutputStream
    ) {
      copyToOutputStream(inputStream, outputStream, isActive = { true }, onBytesCopied = {})
    }

    @Throws(IOException::class)
    fun copyToOutputStream(
      inputStream: InputStream,
      outputStream: OutputStream,
      isActive: () -> Boolean,
      onBytesCopied: (Long) -> Unit
    ) {
      inputStream.use { input ->
        outputStream.use { output ->
          val buffer = ByteArray(BUFFER_SIZE)
          var totalCopied = 0L
          var lastReported = 0L
          while (isActive()) {
            val bytesRead = input.read(buffer)
            if (bytesRead < 0) break
            output.write(buffer, 0, bytesRead)
            totalCopied += bytesRead
            if (totalCopied - lastReported >= PROGRESS_EMIT_STEP_BYTES) {
              lastReported = totalCopied
              onBytesCopied(totalCopied)
            }
          }
          if (totalCopied != lastReported) {
            onBytesCopied(totalCopied)
          }
        }
      }
      Log.d(LocalFileTransferViewModel.TAG, "Both streams closed")
    }

    @JvmStatic fun getDeviceStatus(status: Int): String {
      Log.d(TAG, "Peer Status: $status")
      return when (status) {
        WifiP2pDevice.AVAILABLE -> "Available"
        WifiP2pDevice.INVITED -> "Invited"
        WifiP2pDevice.CONNECTED -> "Connected"
        WifiP2pDevice.FAILED -> "Failed"
        WifiP2pDevice.UNAVAILABLE -> "Unavailable"
        else -> "Unknown"
      }
    }

    // Returns text after location of last slash in the file path
    @JvmStatic fun getFileName(fileUri: Uri) = "$fileUri".substringAfterLast('/')
  }
}
