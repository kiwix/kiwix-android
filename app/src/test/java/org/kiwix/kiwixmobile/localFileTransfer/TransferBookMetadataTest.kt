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

@file:Suppress("PackageNaming")

package org.kiwix.kiwixmobile.localFileTransfer

import android.net.wifi.p2p.WifiP2pInfo
import android.os.Build
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.ObjectOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class TransferBookMetadataTest {
  @Test
  fun `encode and decode preserves book metadata`() {
    val items = listOf(
      FileItem(
        fileUri = null,
        fileName = "wikimed_en_all_mini.zim",
        totalBytes = 410_000_000L,
        bookTitle = "WikiMed Medical Encyclopedia",
        bookDescription = "Offline medical encyclopedia",
        bookFavicon = "base64icon"
      ),
      FileItem(
        fileUri = null,
        fileName = "ted_en_science.zim",
        totalBytes = 627_000_000L,
        bookTitle = "TED Science",
        bookDescription = "",
        bookFavicon = null
      )
    )

    val encoded = TransferBookMetadata.encode(items)
    val decoded = TransferBookMetadata.decode(encoded)

    assertThat(decoded).hasSize(2)
    assertThat(decoded[0].title).isEqualTo("WikiMed Medical Encyclopedia")
    assertThat(decoded[0].description).isEqualTo("Offline medical encyclopedia")
    assertThat(decoded[0].totalBytes).isEqualTo(410_000_000L)
    assertThat(decoded[0].favicon).isEqualTo("base64icon")
    assertThat(decoded[1].title).isEqualTo("TED Science")
    assertThat(decoded[1].description).isEmpty()
    assertThat(decoded[1].totalBytes).isEqualTo(627_000_000L)
    assertThat(decoded[1].favicon).isNull()
  }

  @Test
  fun `decode returns empty list for invalid json`() {
    assertThat(TransferBookMetadata.decode("not-json")).isEmpty()
    assertThat(TransferBookMetadata.decode("")).isEmpty()
  }

  @Test
  fun `FileItem displayTitle falls back to fileName when bookTitle is blank`() {
    val withTitle = FileItem(
      fileUri = null,
      fileName = "wikimed.zim",
      bookTitle = "WikiMed"
    )
    val withoutTitle = FileItem(
      fileUri = null,
      fileName = "wikimed.zim"
    )

    assertThat(withTitle.displayTitle).isEqualTo("WikiMed")
    assertThat(withoutTitle.displayTitle).isEqualTo("wikimed.zim")
  }

  @Test
  fun `FileItem sizeText formats progress during transfer and total size otherwise`() {
    val sending = FileItem(
      fileUri = null,
      fileName = "book.zim",
      fileStatus = FileItem.FileStatus.SENDING,
      transferredBytes = 1024L * 1024L,
      totalBytes = 2L * 1024L * 1024L
    )
    val waiting = FileItem(
      fileUri = null,
      fileName = "book.zim",
      fileStatus = FileItem.FileStatus.TO_BE_SENT,
      totalBytes = 2L * 1024L * 1024L
    )
    val unknownSize = FileItem(fileUri = null, fileName = "book.zim")

    assertThat(sending.sizeText).contains("/")
    assertThat(waiting.sizeText).isNotBlank()
    assertThat(waiting.sizeText).doesNotContain("/")
    assertThat(unknownSize.sizeText).isEmpty()
  }

  @Test
  fun `SenderHandShake and ReceiverHandShake round-trip book metadata`() {
    val sentFiles = listOf(
      FileItem(
        fileUri = null,
        fileName = "wikimed.zim",
        totalBytes = 410_000L,
        bookTitle = "WikiMed",
        bookDescription = "Medical encyclopedia",
        bookFavicon = "icon123"
      )
    )
    val senderManager = mockk<WifiDirectManager>(relaxed = true) {
      every { getFilesForTransfer() } returns sentFiles
    }
    val receivedSlot = slot<List<FileItem>>()
    val receiverManager = mockk<WifiDirectManager>(relaxed = true) {
      every { setFilesForTransfer(capture(receivedSlot)) } returns Unit
    }
    val groupInfo = WifiP2pInfo()
    val wire = ByteArrayOutputStream()

    SenderHandShake(senderManager, groupInfo, Dispatchers.Unconfined)
      .exchangeFileTransferMetadata(ByteArrayInputStream(ByteArray(0)), wire)
    ReceiverHandShake(receiverManager, groupInfo, Dispatchers.Unconfined)
      .exchangeFileTransferMetadata(ByteArrayInputStream(wire.toByteArray()), ByteArrayOutputStream())

    val received = receivedSlot.captured.single()
    assertThat(received.fileName).isEqualTo("wikimed.zim")
    assertThat(received.bookTitle).isEqualTo("WikiMed")
    assertThat(received.bookDescription).isEqualTo("Medical encyclopedia")
    assertThat(received.totalBytes).isEqualTo(410_000L)
    assertThat(received.bookFavicon).isEqualTo("icon123")
  }

  @Test
  fun `ReceiverHandShake handles legacy sender without metadata`() {
    val wire = ByteArrayOutputStream().apply {
      ObjectOutputStream(this).use { oos ->
        oos.writeObject(1)
        oos.writeObject("legacy.zim")
      }
    }
    val receivedSlot = slot<List<FileItem>>()
    val receiverManager = mockk<WifiDirectManager>(relaxed = true) {
      every { setFilesForTransfer(capture(receivedSlot)) } returns Unit
    }

    ReceiverHandShake(receiverManager, WifiP2pInfo(), Dispatchers.Unconfined)
      .exchangeFileTransferMetadata(ByteArrayInputStream(wire.toByteArray()), ByteArrayOutputStream())

    val received = receivedSlot.captured.single()
    assertThat(received.fileName).isEqualTo("legacy.zim")
    assertThat(received.displayTitle).isEqualTo("legacy.zim")
    assertThat(received.totalBytes).isEqualTo(0L)
  }

  @Test
  fun `copyToOutputStream reports progress and stops on cancellation`() {
    val input = ByteArray(256 * 1024) { 1 }
    val output = ByteArrayOutputStream()
    val progressEvents = mutableListOf<Long>()

    WifiDirectManager.copyToOutputStream(
      inputStream = ByteArrayInputStream(input),
      outputStream = output,
      isActive = { progressEvents.isEmpty() },
      onBytesCopied = { progressEvents.add(it) }
    )

    assertThat(progressEvents).isNotEmpty()
    assertThat(output.size()).isLessThan(input.size)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `ReceiverDevice writes via part file and renames to target on success`() = runBlocking {
    val tempDir = Files.createTempDirectory("kiwix-receive-test").toFile()
    val payload = "hello-zim-bytes".toByteArray()
    val port = ServerSocket(0).use { it.localPort }
    val previousPort = WifiDirectManager.fileTransferPort
    WifiDirectManager.fileTransferPort = port
    Dispatchers.setMain(Dispatchers.Unconfined)
    try {
      val manager = mockk<WifiDirectManager>(relaxed = true) {
        coEvery { zimStorageRootPath() } returns "${tempDir.absolutePath}/"
        every { getFilesForTransfer() } returns listOf(
          FileItem(
            fileUri = null,
            fileName = "received.zim",
            totalBytes = payload.size.toLong()
          )
        )
      }
      val receiver = ReceiverDevice(manager, Dispatchers.IO, Dispatchers.Main)
      val receiveJob = async(Dispatchers.IO) { receiver.receive() }

      sendPayloadToLoopback(port, payload)

      assertThat(receiveJob.await()).isTrue()
      val targetFile = File(tempDir, "received.zim")
      assertThat(targetFile).exists()
      assertThat(targetFile.readBytes()).isEqualTo(payload)
      assertThat(File(tempDir, "received.zim.part")).doesNotExist()
      verify { manager.changeStatus(0, FileItem.FileStatus.SENDING) }
      verify { manager.changeStatus(0, FileItem.FileStatus.SENT) }
      verify { manager.updateProgress(0, payload.size.toLong(), payload.size.toLong()) }
    } finally {
      Dispatchers.resetMain()
      WifiDirectManager.fileTransferPort = previousPort
      tempDir.deleteRecursively()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `ReceiverDevice deletes part file and marks error on truncated transfer`() = runBlocking {
    val tempDir = Files.createTempDirectory("kiwix-receive-truncated").toFile()
    val partialPayload = "short".toByteArray()
    val port = ServerSocket(0).use { it.localPort }
    val previousPort = WifiDirectManager.fileTransferPort
    WifiDirectManager.fileTransferPort = port
    Dispatchers.setMain(Dispatchers.Unconfined)
    try {
      val manager = mockk<WifiDirectManager>(relaxed = true) {
        coEvery { zimStorageRootPath() } returns "${tempDir.absolutePath}/"
        every { getFilesForTransfer() } returns listOf(
          FileItem(
            fileUri = null,
            fileName = "truncated.zim",
            totalBytes = 100L
          )
        )
      }
      val receiver = ReceiverDevice(manager, Dispatchers.IO, Dispatchers.Main)
      val receiveJob = async(Dispatchers.IO) { receiver.receive() }

      sendPayloadToLoopback(port, partialPayload)

      assertThat(receiveJob.await()).isFalse()
      assertThat(File(tempDir, "truncated.zim")).doesNotExist()
      assertThat(File(tempDir, "truncated.zim.part")).doesNotExist()
      verify { manager.changeStatus(0, FileItem.FileStatus.ERROR) }
    } finally {
      Dispatchers.resetMain()
      WifiDirectManager.fileTransferPort = previousPort
      tempDir.deleteRecursively()
    }
  }

  private fun sendPayloadToLoopback(port: Int, payload: ByteArray) {
    var lastError: IOException? = null
    repeat(SOCKET_CONNECT_RETRIES) {
      try {
        Socket("127.0.0.1", port).use { socket ->
          socket.getOutputStream().use { out ->
            out.write(payload)
            out.flush()
          }
        }
        return
      } catch (e: IOException) {
        lastError = e
        Thread.sleep(SOCKET_RETRY_DELAY_MS)
      }
    }
    throw lastError ?: IOException("Failed to connect to loopback port $port")
  }

  companion object {
    private const val SOCKET_CONNECT_RETRIES = 40
    private const val SOCKET_RETRY_DELAY_MS = 50L
  }
}
