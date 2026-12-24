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

import android.net.wifi.p2p.WifiP2pDevice
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontWeight.Companion.W400
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.ui.components.ContentLoadingProgressBar
import org.kiwix.kiwixmobile.core.ui.components.KiwixAppBar
import org.kiwix.kiwixmobile.core.ui.components.KiwixButton
import org.kiwix.kiwixmobile.core.ui.components.SwipeRefreshLayout
import org.kiwix.kiwixmobile.core.ui.models.ActionMenuItem
import org.kiwix.kiwixmobile.core.ui.theme.StopServerRed
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.EIGHT_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.FORTY_EIGHT_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.FOUR_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.ONE_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SIXTEEN_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.TWELVE_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.TWENTY_FOUR_DP
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.BooksOnDiskListItem.BookOnDisk
import org.kiwix.kiwixmobile.localFileTransfer.FileItem.FileStatus.ERROR
import org.kiwix.kiwixmobile.localFileTransfer.FileItem.FileStatus.SENDING
import org.kiwix.kiwixmobile.localFileTransfer.FileItem.FileStatus.SENT

const val URIS_KEY = "localFileTransferUriKey"
private const val RECEIVE_TAB_INDEX = 0
private const val SEND_TAB_INDEX = 1
private const val DIVIDER_ALPHA = 0.5f
private val DEVICE_HERO_CIRCLE_SIZE = 56.dp
private val DEVICE_HERO_ICON_SIZE = 26.dp
private val PEER_DIVIDER_START_PADDING = 72.dp

private enum class ReceiveTabState { EMPTY, DISCOVERY, TRANSFER }

@Suppress("ComposableLambdaParameterNaming", "LongParameterList")
@Composable
fun LocalFileTransferScreen(
  state: LocalFileTransferUiState,
  actionMenuItems: List<ActionMenuItem>,
  onDeviceItemClick: (WifiP2pDevice) -> Unit,
  onTabSelected: (Boolean) -> Unit = {},
  onScanClick: () -> Unit = {},
  onBooksSelected: (List<BookOnDisk>) -> Unit = {},
  onCancelTransferClick: () -> Unit = {},
  onDoneClick: () -> Unit = {},
  navigationIcon: @Composable () -> Unit
) {
  var selectedTabIndex by rememberSaveable(state.isReceiver) {
    mutableIntStateOf(if (state.isReceiver) RECEIVE_TAB_INDEX else SEND_TAB_INDEX)
  }
  var showBookPicker by remember { mutableStateOf(false) }
  val isTransferActive = state.transferFiles.any {
    it.fileStatus == SENDING || it.fileStatus == SENT || it.fileStatus == ERROR
  }
  val showScanAction =
    !isTransferActive && (selectedTabIndex == RECEIVE_TAB_INDEX || state.transferFiles.isNotEmpty())

  Scaffold(
    topBar = {
      KiwixAppBar(
        title = stringResource(R.string.transfer_files_title),
        actionMenuItems = if (showScanAction) actionMenuItems else emptyList(),
        navigationIcon = navigationIcon
      )
    }
  ) { padding ->
    Column(modifier = Modifier.fillMaxSize().padding(padding)) {
      TransferModeTabs(
        selectedTabIndex = selectedTabIndex,
        enabled = !isTransferActive,
        onTabSelected = { index ->
          selectedTabIndex = index
          onTabSelected(index == RECEIVE_TAB_INDEX)
        }
      )
      TransferTabBody(
        selectedTabIndex = selectedTabIndex,
        state = state,
        isTransferActive = isTransferActive,
        onDeviceItemClick = onDeviceItemClick,
        onScanClick = onScanClick,
        onSelectBooksClick = {
          if (state.availableBooks.isNotEmpty()) showBookPicker = true else onDoneClick()
        },
        onCancelTransferClick = onCancelTransferClick,
        onDoneClick = onDoneClick,
        modifier = Modifier.weight(1f)
      )
    }
  }

  if (showBookPicker) {
    BookPickerBottomSheet(
      books = state.availableBooks,
      initiallySelectedFileNames = state.transferFiles.map { it.fileName }.toSet(),
      onDismiss = { showBookPicker = false },
      onConfirm = { selected ->
        showBookPicker = false
        onBooksSelected(selected)
      }
    )
  }
}

@Suppress("LongParameterList")
@Composable
private fun TransferTabBody(
  selectedTabIndex: Int,
  state: LocalFileTransferUiState,
  isTransferActive: Boolean,
  onDeviceItemClick: (WifiP2pDevice) -> Unit,
  onScanClick: () -> Unit,
  onSelectBooksClick: () -> Unit,
  onCancelTransferClick: () -> Unit,
  onDoneClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  SwipeRefreshLayout(
    isRefreshing = state.isPeerSearching,
    isEnabled = !isTransferActive,
    onRefresh = onScanClick,
    modifier = modifier
  ) {
    AnimatedContent(targetState = selectedTabIndex, label = "TransferTabContent") { tabIndex ->
      if (tabIndex == RECEIVE_TAB_INDEX) {
        ReceiveTabContent(
          state = state,
          isTransferActive = isTransferActive,
          onDeviceItemClick = onDeviceItemClick,
          onScanClick = onScanClick,
          onCancelTransferClick = onCancelTransferClick,
          onDoneClick = onDoneClick
        )
      } else {
        SendTabContent(
          state = state,
          isTransferActive = isTransferActive,
          onDeviceItemClick = onDeviceItemClick,
          onScanClick = onScanClick,
          onSelectBooksClick = onSelectBooksClick,
          onCancelTransferClick = onCancelTransferClick,
          onDoneClick = onDoneClick
        )
      }
    }
  }
}

@Composable
private fun TransferModeTabs(
  selectedTabIndex: Int,
  enabled: Boolean,
  onTabSelected: (Int) -> Unit
) {
  val tabs = listOf(
    stringResource(R.string.transfer_tab_receive),
    stringResource(R.string.transfer_tab_send)
  )
  Box(modifier = Modifier.fillMaxWidth()) {
    HorizontalDivider(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.BottomCenter),
      color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
      thickness = ONE_DP
    )
    SecondaryTabRow(
      selectedTabIndex = selectedTabIndex,
      containerColor = Color.Transparent,
      divider = {},
      indicator = {
        TabRowDefaults.SecondaryIndicator(
          Modifier.tabIndicatorOffset(selectedTabIndex),
          color = MaterialTheme.colorScheme.primary
        )
      }
    ) {
      tabs.forEachIndexed { index, title ->
        val isSelected = index == selectedTabIndex
        Tab(
          selected = isSelected,
          enabled = enabled,
          onClick = { onTabSelected(index) },
          text = {
            Text(
              text = title,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
              color = if (isSelected) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              }
            )
          },
          modifier = Modifier.height(FORTY_EIGHT_DP)
        )
      }
    }
  }
}

@Composable
private fun ReceiveTabContent(
  state: LocalFileTransferUiState,
  isTransferActive: Boolean,
  onDeviceItemClick: (WifiP2pDevice) -> Unit,
  onScanClick: () -> Unit,
  onCancelTransferClick: () -> Unit,
  onDoneClick: () -> Unit
) {
  val receiveState = when {
    isTransferActive -> ReceiveTabState.TRANSFER
    state.peers.isEmpty() -> ReceiveTabState.EMPTY
    else -> ReceiveTabState.DISCOVERY
  }
  AnimatedContent(targetState = receiveState, label = "ReceiveTabState") { mode ->
    when (mode) {
      ReceiveTabState.EMPTY -> EmptyReceiveState(
        deviceName = state.deviceName,
        isSearching = state.isPeerSearching,
        onScanClick = onScanClick
      )

      ReceiveTabState.DISCOVERY -> PeerDiscoveryList(
        state = state,
        isReceiverTab = true,
        onDeviceItemClick = onDeviceItemClick,
        onScanClick = onScanClick
      )

      ReceiveTabState.TRANSFER -> ActiveTransferList(
        state = state,
        isReceiverTab = true,
        onCancelTransferClick = onCancelTransferClick,
        onDoneClick = onDoneClick
      )
    }
  }
}

@Suppress("LongParameterList")
@Composable
private fun SendTabContent(
  state: LocalFileTransferUiState,
  isTransferActive: Boolean,
  onDeviceItemClick: (WifiP2pDevice) -> Unit,
  onScanClick: () -> Unit,
  onSelectBooksClick: () -> Unit,
  onCancelTransferClick: () -> Unit,
  onDoneClick: () -> Unit
) {
  when {
    state.transferFiles.isEmpty() -> EmptySendState(onSelectBooksClick = onSelectBooksClick)
    isTransferActive -> ActiveTransferList(
      state = state,
      isReceiverTab = false,
      onCancelTransferClick = onCancelTransferClick,
      onDoneClick = onDoneClick
    )

    else -> PeerDiscoveryList(
      state = state,
      isReceiverTab = false,
      onDeviceItemClick = onDeviceItemClick,
      onScanClick = onScanClick
    )
  }
}

@Composable
private fun ActiveTransferList(
  state: LocalFileTransferUiState,
  isReceiverTab: Boolean,
  onCancelTransferClick: () -> Unit,
  onDoneClick: () -> Unit
) {
  val peerLabel = state.connectedDeviceName.ifBlank {
    state.peers.firstOrNull()?.deviceName.orEmpty()
  }
  val allCompleted = state.transferFiles.isNotEmpty() &&
    state.transferFiles.all { it.fileStatus == SENT }
  val allFinished = state.transferFiles.isNotEmpty() &&
    state.transferFiles.all { it.fileStatus == SENT || it.fileStatus == ERROR }
  val completedCount = state.transferFiles.count { it.fileStatus == SENT }

  Column(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentPadding = PaddingValues(bottom = SIXTEEN_DP)
    ) {
      if (peerLabel.isNotBlank()) {
        item(key = "connected_peer") {
          ConnectedPeerHeader(
            peerLabel = peerLabel,
            showDisconnect = !allFinished,
            onDisconnectClick = onCancelTransferClick,
            modifier = Modifier.animateItem()
          )
        }
      }
      item(key = "transfer_header") {
        TransferProgressHeader(
          isReceiverTab = isReceiverTab,
          allCompleted = allCompleted,
          completedCount = completedCount,
          totalCount = state.transferFiles.size,
          modifier = Modifier.animateItem()
        )
      }
      transferFileItems(
        files = state.transferFiles,
        showStatus = true,
        onCancelTransferClick = onCancelTransferClick
      )
      if (!allFinished) {
        item(key = "transfer_footer_hint") {
          ListFooterHint(
            text = stringResource(R.string.transfer_keep_nearby_hint),
            modifier = Modifier.animateItem()
          )
        }
      }
    }
    if (allFinished) {
      TransferCompletedFooter(
        isReceiverTab = isReceiverTab,
        allCompleted = allCompleted,
        onDoneClick = onDoneClick
      )
    }
  }
}

@Composable
private fun ConnectedPeerHeader(
  peerLabel: String,
  showDisconnect: Boolean,
  onDisconnectClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(start = SIXTEEN_DP, end = EIGHT_DP, top = TWELVE_DP, bottom = TWELVE_DP),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = stringResource(R.string.connected_to_device),
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = W400),
        color = MaterialTheme.colorScheme.onSecondary
      )
      Spacer(modifier = Modifier.height(FOUR_DP))
      Text(
        text = peerLabel,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
    if (showDisconnect) {
      Spacer(modifier = Modifier.width(EIGHT_DP))
      Box(
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(FOUR_DP))
          .clickable(onClick = onDisconnectClick)
          .padding(horizontal = TWELVE_DP, vertical = EIGHT_DP),
        contentAlignment = Alignment.Center
      ) {
        Text(
          text = stringResource(R.string.disconnect_device_action),
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Medium,
          color = StopServerRed
        )
      }
    }
  }
  SectionDivider()
}

@Composable
private fun TransferProgressHeader(
  isReceiverTab: Boolean,
  allCompleted: Boolean,
  completedCount: Int,
  totalCount: Int,
  modifier: Modifier = Modifier
) {
  val headerRes = when {
    isReceiverTab && allCompleted -> R.string.transfer_section_received
    isReceiverTab -> R.string.transfer_section_receiving
    allCompleted -> R.string.transfer_section_sent
    else -> R.string.transfer_section_sending
  }
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(start = SIXTEEN_DP, end = SIXTEEN_DP, top = SIXTEEN_DP, bottom = EIGHT_DP),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = stringResource(headerRes),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1f)
    )
    if (!allCompleted && totalCount > 1) {
      Text(
        text = "$completedCount / $totalCount",
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = W400),
        color = MaterialTheme.colorScheme.onSecondary
      )
    }
  }
}

@Composable
private fun TransferCompletedFooter(
  isReceiverTab: Boolean,
  allCompleted: Boolean,
  onDoneClick: () -> Unit
) {
  val hintRes = when {
    !allCompleted -> R.string.error_during_transfer
    isReceiverTab -> R.string.all_files_saved_hint
    else -> R.string.all_files_sent_hint
  }
  val buttonRes = if (allCompleted && isReceiverTab) {
    R.string.transfer_complete_open_library
  } else {
    R.string.transfer_done_button
  }
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = SIXTEEN_DP, vertical = TWELVE_DP),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Text(
      text = stringResource(hintRes),
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = W400),
      color = MaterialTheme.colorScheme.onSecondary,
      textAlign = TextAlign.Center
    )
    Spacer(modifier = Modifier.height(TWELVE_DP))
    KiwixButton(
      buttonText = stringResource(buttonRes),
      clickListener = onDoneClick,
      modifier = Modifier.fillMaxWidth()
    )
  }
}

@Composable
private fun PeerDiscoveryList(
  state: LocalFileTransferUiState,
  isReceiverTab: Boolean,
  onDeviceItemClick: (WifiP2pDevice) -> Unit,
  onScanClick: () -> Unit
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = TWENTY_FOUR_DP)
  ) {
    if (isReceiverTab && state.deviceName.isNotBlank()) {
      item(key = "device_visibility_header") {
        DeviceVisibilityHeader(deviceName = state.deviceName, modifier = Modifier.animateItem())
      }
    }
    if (!isReceiverTab && state.transferFiles.isNotEmpty()) {
      item(key = "files_header") {
        SectionCategoryHeader(
          title = stringResource(R.string.files_for_transfer_section_title),
          modifier = Modifier.animateItem()
        )
      }
      transferFileItems(files = state.transferFiles, showStatus = false)
      item(key = "files_divider") { SectionDivider() }
    }
    item(key = "peers_header") {
      SectionCategoryHeader(
        title = stringResource(R.string.nearby_devices_section_title),
        modifier = Modifier.animateItem()
      )
    }
    if (state.peers.isEmpty()) {
      item(key = "peers_empty") {
        EmptyPeersRow(
          isSearching = state.isPeerSearching,
          onScanClick = onScanClick,
          modifier = Modifier.animateItem()
        )
      }
    } else {
      peerDeviceItems(state.peers, isReceiverTab, onDeviceItemClick)
    }
  }
}

private fun LazyListScope.transferFileItems(
  files: List<FileItem>,
  showStatus: Boolean,
  onCancelTransferClick: () -> Unit = {}
) {
  itemsIndexed(
    items = files,
    key = { index, file -> "file_${showStatus}_${index}_${file.fileName}" }
  ) { index, file ->
    TransferFileItem(
      index = index,
      fileItem = file,
      modifier = Modifier.animateItem(),
      showStatus = showStatus,
      onCancelClick = onCancelTransferClick
    )
    if (index < files.lastIndex) {
      HorizontalDivider(
        modifier = Modifier.padding(horizontal = SIXTEEN_DP),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
        thickness = ONE_DP
      )
    }
  }
}

private fun LazyListScope.peerDeviceItems(
  peers: List<WifiP2pDevice>,
  isReceiverTab: Boolean,
  onDeviceItemClick: (WifiP2pDevice) -> Unit
) {
  itemsIndexed(
    items = peers,
    key = { _, device -> "peer_${device.deviceAddress}" }
  ) { index, device ->
    PeerDeviceItem(
      wifiP2PDevice = device,
      onDeviceItemClick = onDeviceItemClick,
      modifier = Modifier.animateItem(),
      isReceiver = isReceiverTab
    )
    if (index < peers.lastIndex) {
      HorizontalDivider(
        modifier = Modifier.padding(start = PEER_DIVIDER_START_PADDING),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
        thickness = ONE_DP
      )
    }
  }
  if (isReceiverTab) {
    item(key = "peers_footer") {
      ListFooterHint(
        text = stringResource(R.string.receive_footer_hint),
        modifier = Modifier.animateItem()
      )
    }
  }
}

@Composable
private fun DeviceVisibilityHeader(
  deviceName: String,
  modifier: Modifier = Modifier
) {
  val deviceNameDescription = stringResource(R.string.device_name)
  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = TWENTY_FOUR_DP, vertical = TWENTY_FOUR_DP)
      .semantics { contentDescription = deviceNameDescription },
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Surface(
      modifier = Modifier.size(DEVICE_HERO_CIRCLE_SIZE),
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surfaceVariant
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          painter = painterResource(R.drawable.ic_hotspot),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(DEVICE_HERO_ICON_SIZE)
        )
      }
    }
    Spacer(modifier = Modifier.height(TWELVE_DP))
    Text(
      text = deviceName,
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Medium,
      color = MaterialTheme.colorScheme.onSurface
    )
    Spacer(modifier = Modifier.height(FOUR_DP))
    Text(
      text = stringResource(R.string.visible_to_nearby_kiwix),
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = W400),
      color = MaterialTheme.colorScheme.onSecondary
    )
  }
  SectionDivider()
}

@Composable
private fun EmptyReceiveState(
  deviceName: String,
  isSearching: Boolean,
  onScanClick: () -> Unit
) {
  val deviceNameDescription = stringResource(R.string.device_name)
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = TWENTY_FOUR_DP),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    if (isSearching) {
      ContentLoadingProgressBar()
    } else {
      Icon(
        painter = painterResource(R.drawable.ic_hotspot),
        contentDescription = null,
        modifier = Modifier.size(FORTY_EIGHT_DP),
        tint = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    Spacer(modifier = Modifier.height(SIXTEEN_DP))
    if (deviceName.isNotBlank()) {
      Text(
        text = stringResource(R.string.visible_as_device, deviceName),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { contentDescription = deviceNameDescription }
      )
      Spacer(modifier = Modifier.height(EIGHT_DP))
    }
    EmptyPeersBody(isSearching = isSearching, onScanClick = onScanClick)
  }
}

@Composable
private fun EmptyPeersRow(
  isSearching: Boolean,
  onScanClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(SIXTEEN_DP),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    if (isSearching) {
      ContentLoadingProgressBar()
      Spacer(modifier = Modifier.height(TWELVE_DP))
    }
    EmptyPeersBody(isSearching = isSearching, onScanClick = onScanClick)
  }
}

@Composable
private fun EmptyPeersBody(
  isSearching: Boolean,
  onScanClick: () -> Unit
) {
  Text(
    text = stringResource(
      if (isSearching) R.string.searching_nearby_devices else R.string.no_nearby_devices_title
    ),
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurface,
    textAlign = TextAlign.Center
  )
  Spacer(modifier = Modifier.height(EIGHT_DP))
  Text(
    text = stringResource(R.string.keep_kiwix_open_hint),
    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = W400),
    color = MaterialTheme.colorScheme.onSecondary,
    textAlign = TextAlign.Center
  )
  if (!isSearching) {
    Spacer(modifier = Modifier.height(TWENTY_FOUR_DP))
    KiwixButton(buttonText = stringResource(R.string.scan_for_devices), clickListener = onScanClick)
  }
}

@Composable
private fun EmptySendState(onSelectBooksClick: () -> Unit) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = TWENTY_FOUR_DP),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Icon(
      painter = painterResource(R.drawable.baseline_share_24),
      contentDescription = null,
      modifier = Modifier.size(FORTY_EIGHT_DP),
      tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(SIXTEEN_DP))
    Text(
      text = stringResource(R.string.select_books_to_send_title),
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurface,
      textAlign = TextAlign.Center
    )
    Spacer(modifier = Modifier.height(EIGHT_DP))
    Text(
      text = stringResource(R.string.select_books_to_send_hint),
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = W400),
      color = MaterialTheme.colorScheme.onSecondary,
      textAlign = TextAlign.Center
    )
    Spacer(modifier = Modifier.height(TWENTY_FOUR_DP))
    KiwixButton(
      buttonText = stringResource(R.string.select_books_button),
      clickListener = onSelectBooksClick
    )
  }
}

@Composable
internal fun SectionCategoryHeader(title: String, modifier: Modifier = Modifier) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.onSurface,
    modifier = modifier
      .fillMaxWidth()
      .padding(start = SIXTEEN_DP, end = SIXTEEN_DP, top = SIXTEEN_DP, bottom = EIGHT_DP)
  )
}

@Composable
internal fun SectionDivider() {
  HorizontalDivider(
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
    thickness = ONE_DP
  )
}

@Composable
private fun ListFooterHint(text: String, modifier: Modifier = Modifier) {
  SectionDivider()
  Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSecondary,
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = SIXTEEN_DP, vertical = SIXTEEN_DP)
  )
}
