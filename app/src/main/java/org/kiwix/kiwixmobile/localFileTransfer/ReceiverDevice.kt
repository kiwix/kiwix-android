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

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.di.MainDispatcher
import org.kiwix.kiwixmobile.core.utils.files.Log
import org.kiwix.kiwixmobile.localFileTransfer.WifiDirectManager.Companion.copyToOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import kotlin.coroutines.coroutineContext

/**
 * Helper class for the local file sharing module.
 *
 * Once the handshake has successfully taken place, this async-task is used to receive files from
 * the sender device on the FILE_TRANSFER_PORT port. No. of files to be received (and their names)
 * are learnt beforehand during the handshake.
 *
 * A single Task is used for the entire file transfer (the server socket accepts connections as
 * many times as the no. of files).
 */
internal class ReceiverDevice(
  private val wifiDirectManager: WifiDirectManager,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
  @param:MainDispatcher private val mainDispatcher: MainCoroutineDispatcher
) {
  suspend fun receive(): Boolean =
    try {
      withContext(ioDispatcher) {
        ServerSocket(WifiDirectManager.fileTransferPort).use { serverSocket ->
          val closeHandle =
            coroutineContext.job.invokeOnCompletion { runCatching { serverSocket.close() } }
          try {
            Log.d(TAG, "Server: Socket opened at " + WifiDirectManager.fileTransferPort)
            val zimStorageRootPath = wifiDirectManager.zimStorageRootPath()
            val fileItems = wifiDirectManager.getFilesForTransfer()
            var isTransferErrorFree = true
            Log.d(TAG, "Expecting " + fileItems.size + " files")
            fileItems
              .asSequence()
              .takeWhile { isActive }
              .forEachIndexed { index, fileItem ->
                if (!receiveSingleFile(serverSocket, zimStorageRootPath, index, fileItem)) {
                  isTransferErrorFree = false
                }
              }
            isTransferErrorFree && isActive
          } finally {
            closeHandle.dispose()
          }
        }
      }
    } catch (e: IOException) {
      e.message?.let {
        Log.e(TAG, "Unable to accomplish the operation we were trying to do", e)
      }
      false // Returned when an error was encountered during transfer
    }

  private suspend fun receiveSingleFile(
    serverSocket: ServerSocket,
    zimStorageRootPath: String,
    fileItemIndex: Int,
    fileItem: FileItem
  ): Boolean {
    val targetFile = File(zimStorageRootPath + fileItem.fileName)
    val partFile = File(zimStorageRootPath + fileItem.fileName + PART_SUFFIX)
    val currentJob = coroutineContext.job
    return try {
      serverSocket.accept().use { client ->
        val clientClose = currentJob.invokeOnCompletion { runCatching { client.close() } }
        try {
          val bytesCopied = copyFromClient(client, targetFile, partFile, fileItemIndex, fileItem, currentJob)
          finalizeReceivedFile(partFile, targetFile, fileItemIndex, fileItem.totalBytes, bytesCopied, currentJob)
        } finally {
          clientClose.dispose()
        }
      }
    } catch (e: IOException) {
      partFile.delete()
      if (currentJob.isActive) {
        e.message?.let { Log.e(TAG, "Unable to accomplish the operation we were trying to do", e) }
        publishProgress(fileItemIndex, FileItem.FileStatus.ERROR)
      }
      false
    }
  }

  @Suppress("LongParameterList")
  private suspend fun copyFromClient(
    client: Socket,
    targetFile: File,
    partFile: File,
    fileItemIndex: Int,
    fileItem: FileItem,
    currentJob: Job
  ): Long {
    Log.d(TAG, "Sender device connected for ${fileItem.fileName}")
    publishProgress(fileItemIndex, FileItem.FileStatus.SENDING)
    val dirs = targetFile.parentFile
    if (dirs != null && !dirs.exists() && !dirs.mkdirs()) {
      throw IOException("Required parent directories couldn't be created")
    }
    var bytesCopied = 0L
    copyToOutputStream(
      inputStream = client.getInputStream(),
      outputStream = FileOutputStream(partFile),
      isActive = { currentJob.isActive },
      onBytesCopied = { copied ->
        bytesCopied = copied
        wifiDirectManager.updateProgress(fileItemIndex, copied, fileItem.totalBytes)
      }
    )
    return bytesCopied
  }

  @Suppress("LongParameterList")
  private suspend fun finalizeReceivedFile(
    partFile: File,
    targetFile: File,
    fileItemIndex: Int,
    totalBytes: Long,
    bytesCopied: Long,
    currentJob: Job
  ): Boolean {
    val isTruncated = totalBytes > 0L && bytesCopied < totalBytes
    if (currentJob.isActive && !isTruncated && partFile.renameTo(targetFile)) {
      publishProgress(fileItemIndex, FileItem.FileStatus.SENT)
      return true
    }
    partFile.delete()
    if (currentJob.isActive) {
      publishProgress(fileItemIndex, FileItem.FileStatus.ERROR)
    }
    return false
  }

  private suspend fun publishProgress(
    fileIndex: Int,
    fileStatus: FileItem.FileStatus
  ) {
    withContext(mainDispatcher) {
      wifiDirectManager.changeStatus(fileIndex, fileStatus)
    }
  }

  companion object {
    private const val TAG = "ReceiverDevice"
    private const val PART_SUFFIX = ".part"
  }
}
