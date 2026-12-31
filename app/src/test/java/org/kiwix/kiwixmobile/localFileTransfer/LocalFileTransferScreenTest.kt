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

package org.kiwix.kiwixmobile.localFileTransfer

import android.net.wifi.p2p.WifiP2pDevice
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.entity.LibkiwixBook
import org.kiwix.kiwixmobile.core.page.SEARCH_ICON_TESTING_TAG
import org.kiwix.kiwixmobile.core.reader.ZimReaderSource
import org.kiwix.kiwixmobile.core.ui.models.ActionMenuItem
import org.kiwix.kiwixmobile.core.ui.models.IconItem
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.BooksOnDiskListItem.BookOnDisk
import org.kiwix.sharedFunctions.TestApplication
import org.kiwix.sharedFunctions.assertAccessibilitySemantics
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class LocalFileTransferScreenTest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  private val context get() = RuntimeEnvironment.getApplication()

  private fun createTestState(
    deviceName: String = "Pixel 9",
    connectedDeviceName: String = "",
    isReceiver: Boolean = true,
    isPeerSearching: Boolean = false,
    peers: List<WifiP2pDevice> = emptyList(),
    transferFiles: List<FileItem> = emptyList(),
    availableBooks: List<BookOnDisk> = emptyList()
  ): LocalFileTransferUiState = LocalFileTransferUiState(
    deviceName = deviceName,
    connectedDeviceName = connectedDeviceName,
    isReceiver = isReceiver,
    isPeerSearching = isPeerSearching,
    peers = peers,
    transferFiles = transferFiles,
    availableBooks = availableBooks
  )

  private fun renderScreen(
    state: LocalFileTransferUiState,
    actionMenuItems: List<ActionMenuItem> = emptyList(),
    onDeviceItemClick: (WifiP2pDevice) -> Unit = {},
    onTabSelected: (Boolean) -> Unit = {},
    onScanClick: () -> Unit = {},
    onBooksSelected: (List<BookOnDisk>) -> Unit = {},
    onCancelTransferClick: () -> Unit = {},
    onDoneClick: () -> Unit = {}
  ) {
    composeTestRule.setContent {
      LocalFileTransferScreen(
        state = state,
        actionMenuItems = actionMenuItems,
        onDeviceItemClick = onDeviceItemClick,
        onTabSelected = onTabSelected,
        onScanClick = onScanClick,
        onBooksSelected = onBooksSelected,
        onCancelTransferClick = onCancelTransferClick,
        onDoneClick = onDoneClick,
        navigationIcon = {}
      )
    }
  }

  private fun createBookOnDisk(
    id: String,
    title: String,
    description: String,
    fileName: String,
    sizeBytes: String
  ): BookOnDisk {
    val book: LibkiwixBook = mockk(relaxed = true) {
      every { this@mockk.id } returns id
      every { this@mockk.title } returns title
      every { this@mockk.description } returns description
      every { this@mockk.size } returns sizeBytes
      every { this@mockk.favicon } returns ""
    }
    val zimReaderSource: ZimReaderSource = mockk(relaxed = true) {
      every { toDatabase() } returns "/storage/emulated/0/Kiwix/$fileName"
    }
    return mockk(relaxed = true) {
      every { this@mockk.book } returns book
      every { this@mockk.zimReaderSource } returns zimReaderSource
    }
  }

  @Test
  fun localFileTransferScreen_showsTransferFilesTitleAndTabs() {
    renderScreen(createTestState())

    composeTestRule.onNodeWithText(context.getString(R.string.transfer_files_title))
      .assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.transfer_tab_receive))
      .assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.transfer_tab_send))
      .assertIsDisplayed()
  }

  @Test
  fun localFileTransferScreen_receiveEmptyState_displaysDeviceNameAndScanButton() {
    var scanClicked = false
    renderScreen(
      state = createTestState(deviceName = "My Pixel 9", isReceiver = true),
      onScanClick = { scanClicked = true }
    )

    composeTestRule
      .onNodeWithContentDescription(context.getString(R.string.device_name))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.no_nearby_devices_title))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.scan_for_devices), ignoreCase = true)
      .performClick()

    assertTrue(scanClicked)
  }

  @Test
  fun localFileTransferScreen_nearbyPeers_invokesCallbackOnClick() {
    var clickedPeer: WifiP2pDevice? = null
    val peer = WifiP2pDevice().apply {
      deviceName = "Moto G86 Power"
      deviceAddress = "aa:bb:cc:dd:ee:01"
    }
    renderScreen(
      state = createTestState(isReceiver = true, peers = listOf(peer)),
      onDeviceItemClick = { clickedPeer = it }
    )

    composeTestRule.onNodeWithText("Moto G86 Power").assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.connect_device_action))
      .assertIsDisplayed()
    composeTestRule.onNodeWithText("Moto G86 Power").performClick()

    assertEquals(peer, clickedPeer)
  }

  @Test
  fun localFileTransferScreen_sendEmptyState_displaysSelectBooksButton() {
    var doneClicked = false
    renderScreen(
      state = createTestState(isReceiver = false, transferFiles = emptyList()),
      onDoneClick = { doneClicked = true }
    )

    composeTestRule
      .onNodeWithText(context.getString(R.string.select_books_to_send_title))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.select_books_button), ignoreCase = true)
      .performClick()

    assertTrue(doneClicked)
  }

  @Test
  fun localFileTransferScreen_activeTransfer_displaysBookDetailsAndDisconnect() {
    var cancelClicked = false
    val files = listOf(
      FileItem(
        fileUri = null,
        fileName = "wikimed.zim",
        fileStatus = FileItem.FileStatus.SENDING,
        progress = 60,
        transferredBytes = 600_000L,
        totalBytes = 1_000_000L,
        bookTitle = "WikiMed Medical Encyclopedia",
        bookDescription = "Offline medical encyclopedia"
      ),
      FileItem(
        fileUri = null,
        fileName = "fallback_only.zim",
        fileStatus = FileItem.FileStatus.TO_BE_SENT
      )
    )
    renderScreen(
      state = createTestState(
        isReceiver = true,
        connectedDeviceName = "Moto G86 Power",
        transferFiles = files
      ),
      onCancelTransferClick = { cancelClicked = true }
    )

    composeTestRule.onNodeWithText("Moto G86 Power").assertIsDisplayed()
    composeTestRule.onNodeWithText("WikiMed Medical Encyclopedia").assertIsDisplayed()
    composeTestRule.onNodeWithText("Offline medical encyclopedia").assertIsDisplayed()
    composeTestRule.onNodeWithText("fallback_only.zim").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("${FILE_ITEM_STATUS_ICON_TESTING_TAG}0", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("${FILE_ITEM_STATUS_ICON_TESTING_TAG}1", useUnmergedTree = true)
      .assertExists()
    composeTestRule.assertAccessibilitySemantics()
    composeTestRule.onNodeWithText(context.getString(R.string.disconnect_device_action))
      .performClick()

    assertTrue(cancelClicked)
  }

  @Test
  fun localFileTransferScreen_receiveCompleted_showsOpenLibraryButton() {
    var doneClicked = false
    val files = listOf(
      FileItem(
        fileUri = null,
        fileName = "wikimed.zim",
        fileStatus = FileItem.FileStatus.SENT,
        bookTitle = "WikiMed"
      )
    )
    renderScreen(
      state = createTestState(
        isReceiver = true,
        connectedDeviceName = "Moto G86 Power",
        transferFiles = files
      ),
      onDoneClick = { doneClicked = true }
    )

    composeTestRule
      .onNodeWithText(context.getString(R.string.transfer_section_received))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.all_files_saved_hint))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.transfer_complete_open_library), ignoreCase = true)
      .performClick()

    assertTrue(doneClicked)
  }

  @Test
  fun localFileTransferScreen_sendCompleted_showsDoneButton() {
    var doneClicked = false
    val files = listOf(
      FileItem(
        fileUri = null,
        fileName = "wikimed.zim",
        fileStatus = FileItem.FileStatus.SENT,
        bookTitle = "WikiMed"
      )
    )
    renderScreen(
      state = createTestState(
        isReceiver = false,
        connectedDeviceName = "Moto G86 Power",
        transferFiles = files
      ),
      onDoneClick = { doneClicked = true }
    )

    composeTestRule
      .onNodeWithText(context.getString(R.string.transfer_section_sent))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.all_files_sent_hint))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.transfer_done_button).uppercase())
      .performClick()

    assertTrue(doneClicked)
  }

  @Test
  fun localFileTransferScreen_transferFailed_showsDoneButtonAndErrorHint() {
    var doneClicked = false
    val files = listOf(
      FileItem(
        fileUri = null,
        fileName = "wikimed.zim",
        fileStatus = FileItem.FileStatus.ERROR,
        bookTitle = "WikiMed"
      )
    )
    renderScreen(
      state = createTestState(
        isReceiver = true,
        transferFiles = files
      ),
      onDoneClick = { doneClicked = true }
    )

    composeTestRule
      .onNodeWithText(context.getString(R.string.error_during_transfer))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.transfer_done_button), ignoreCase = true)
      .performClick()

    assertTrue(doneClicked)
  }

  @Test
  fun localFileTransferScreen_topBarAction_triggersScanWhenIdle() {
    var actionClicked = false
    val menuItems = listOf(
      ActionMenuItem(
        icon = IconItem.Drawable(R.drawable.ic_hotspot),
        contentDescription = R.string.scan_for_devices,
        onClick = { actionClicked = true },
        testingTag = SEARCH_ICON_TESTING_TAG
      )
    )
    renderScreen(
      state = createTestState(isReceiver = true),
      actionMenuItems = menuItems
    )

    composeTestRule.onNodeWithTag(SEARCH_ICON_TESTING_TAG).performClick()

    assertTrue(actionClicked)
  }

  @Test
  fun localFileTransferScreen_sendEmptyState_opensBookPickerAndConfirmsSelection() {
    val book1 = createBookOnDisk(
      id = "book-1",
      title = "WikiMed",
      description = "Offline medical encyclopedia",
      fileName = "wikimed.zim",
      sizeBytes = "410000"
    )
    val book2 = createBookOnDisk(
      id = "book-2",
      title = "TED Science",
      description = "",
      fileName = "ted.zim",
      sizeBytes = "620000"
    )
    var confirmedBooks: List<BookOnDisk> = emptyList()
    renderScreen(
      state = createTestState(
        isReceiver = false,
        transferFiles = emptyList(),
        availableBooks = listOf(book1, book2)
      ),
      onBooksSelected = { confirmedBooks = it }
    )

    composeTestRule
      .onNodeWithText(context.getString(R.string.select_books_button), ignoreCase = true)
      .performClick()

    composeTestRule
      .onNodeWithText(context.getString(R.string.select_books_sheet_title))
      .assertIsDisplayed()
    composeTestRule.onNodeWithText("WikiMed").assertIsDisplayed()
    composeTestRule.onNodeWithText("Offline medical encyclopedia").assertIsDisplayed()
    composeTestRule.onNodeWithText("TED Science").assertExists()

    composeTestRule.onNodeWithText("WikiMed").performClick()
    composeTestRule.onNodeWithText("WikiMed").performClick()
    composeTestRule.onNodeWithText("WikiMed").performClick()

    composeTestRule
      .onNodeWithText(context.getString(R.string.confirm_selected_books, 1), ignoreCase = true)
      .performClick()

    assertEquals(listOf(book1), confirmedBooks)
  }

  @Test
  fun localFileTransferScreen_sendTab_displaysSelectedFilesAndSearchingPeers() {
    val file = FileItem(
      fileUri = null,
      fileName = "wikimed.zim",
      totalBytes = 410_000L,
      bookTitle = "WikiMed"
    )
    renderScreen(
      state = createTestState(
        isReceiver = false,
        isPeerSearching = true,
        peers = emptyList(),
        transferFiles = listOf(file)
      )
    )

    composeTestRule
      .onNodeWithText(context.getString(R.string.files_for_transfer_section_title))
      .assertIsDisplayed()
    composeTestRule.onNodeWithText("WikiMed").assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.nearby_devices_section_title))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.searching_nearby_devices))
      .assertIsDisplayed()
  }

  @Test
  fun localFileTransferScreen_switchingTabs_invokesOnTabSelected() {
    val selectedModes = mutableListOf<Boolean>()
    renderScreen(
      state = createTestState(isReceiver = true),
      onTabSelected = { selectedModes.add(it) }
    )

    composeTestRule
      .onNodeWithText(context.getString(R.string.transfer_tab_send))
      .performClick()
    composeTestRule
      .onNodeWithText(context.getString(R.string.transfer_tab_receive))
      .performClick()

    assertEquals(2, selectedModes.size)
    assertFalse(selectedModes[0])
    assertTrue(selectedModes[1])
  }
}
