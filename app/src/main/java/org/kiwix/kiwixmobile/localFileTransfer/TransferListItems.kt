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

import android.net.wifi.p2p.WifiP2pDevice
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontWeight.Companion.W400
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.kiwix.kiwixmobile.R.drawable
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.ui.components.BookIcon
import org.kiwix.kiwixmobile.core.ui.components.ContentLoadingProgressBar
import org.kiwix.kiwixmobile.core.ui.components.ProgressBarStyle
import org.kiwix.kiwixmobile.core.ui.theme.StartServerGreen
import org.kiwix.kiwixmobile.core.ui.theme.StopServerRed
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.DOWNLOAD_BUTTON_ICON_SIZE
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.DOWNLOAD_BUTTON_SIZE
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.EIGHT_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.FILE_ITEM_ICON_SIZE
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.FOUR_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.ONE_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SIXTEEN_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SIX_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.TWELVE_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.ZERO_DP
import org.kiwix.kiwixmobile.localFileTransfer.FileItem.FileStatus.ERROR
import org.kiwix.kiwixmobile.localFileTransfer.FileItem.FileStatus.SENDING
import org.kiwix.kiwixmobile.localFileTransfer.FileItem.FileStatus.SENT
import org.kiwix.kiwixmobile.localFileTransfer.FileItem.FileStatus.TO_BE_SENT
import org.kiwix.kiwixmobile.ui.BookDescription
import org.kiwix.kiwixmobile.ui.BookTitle

const val FILE_ITEM_STATUS_ICON_TESTING_TAG = "fileItemStatusIconTestingTag"
private val PEER_AVATAR_SIZE = 40.dp
private val PEER_AVATAR_ICON_SIZE = 20.dp

@Composable
fun TransferFileItem(
  index: Int,
  fileItem: FileItem,
  modifier: Modifier = Modifier,
  showStatus: Boolean = true,
  onCancelClick: () -> Unit = {}
) {
  val isSending = showStatus && fileItem.fileStatus == SENDING
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = SIXTEEN_DP, vertical = SIXTEEN_DP),
    verticalAlignment = Alignment.Top
  ) {
    BookIcon(iconSource = fileItem.bookFavicon, isOnlineLibrary = false)
    Column(
      modifier = Modifier
        .weight(1f)
        .padding(start = SIXTEEN_DP, end = if (showStatus) TWELVE_DP else ZERO_DP)
    ) {
      BookTitle(fileItem.displayTitle)
      if (fileItem.bookDescription.isNotBlank()) {
        Spacer(modifier = Modifier.height(FOUR_DP))
        BookDescription(
          bookDescription = fileItem.bookDescription,
          style = MaterialTheme.typography.bodyMedium.copy(
            color = MaterialTheme.colorScheme.onSecondary
          ),
          color = Color.Unspecified,
          minLines = 1
        )
      }
      if (isSending) {
        TransferProgressBarRow(fileItem = fileItem)
      } else {
        TransferStatusSubtitle(fileItem = fileItem, showStatus = showStatus)
      }
    }
    if (showStatus) {
      Box(modifier = Modifier.align(Alignment.CenterVertically)) {
        if (isSending) {
          StopTransferButton(index = index, onClick = onCancelClick)
        } else {
          FileStatusIndicator(index = index, status = fileItem.fileStatus)
        }
      }
    }
  }
}

@Composable
private fun TransferProgressBarRow(fileItem: FileItem) {
  Spacer(modifier = Modifier.height(EIGHT_DP))
  ContentLoadingProgressBar(
    progressBarStyle = ProgressBarStyle.HORIZONTAL,
    progress = fileItem.progress,
    progressBarColor = MaterialTheme.colorScheme.primary
  )
  Spacer(modifier = Modifier.height(SIX_DP))
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(
      text = stringResource(fileStatusLabel(fileItem.fileStatus)),
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = W400),
      color = MaterialTheme.colorScheme.onSecondary,
      modifier = Modifier.weight(1f)
    )
    if (fileItem.sizeText.isNotBlank()) {
      Text(
        text = fileItem.sizeText,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = W400),
        color = MaterialTheme.colorScheme.onSecondary
      )
    }
  }
}

@Composable
private fun TransferStatusSubtitle(fileItem: FileItem, showStatus: Boolean) {
  val subtitle = if (showStatus) {
    val statusText = stringResource(fileStatusLabel(fileItem.fileStatus))
    if (fileItem.sizeText.isNotBlank()) "$statusText • ${fileItem.sizeText}" else statusText
  } else {
    fileItem.sizeText
  }
  if (subtitle.isNotBlank()) {
    Spacer(modifier = Modifier.height(SIX_DP))
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = W400),
      color = if (fileItem.fileStatus == ERROR) StopServerRed else MaterialTheme.colorScheme.onSecondary
    )
  }
}

@Composable
private fun StopTransferButton(index: Int, onClick: () -> Unit) {
  val buttonShape = RoundedCornerShape(FOUR_DP)
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .size(DOWNLOAD_BUTTON_SIZE)
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center
  ) {
    Box(
      modifier = Modifier
        .size(DOWNLOAD_BUTTON_SIZE)
        .clip(buttonShape)
        .border(BorderStroke(ONE_DP, MaterialTheme.colorScheme.outlineVariant), buttonShape),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        painter = painterResource(drawable.ic_stop_24dp),
        contentDescription = stringResource(R.string.stop),
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
          .size(DOWNLOAD_BUTTON_ICON_SIZE)
          .testTag("$FILE_ITEM_STATUS_ICON_TESTING_TAG$index")
      )
    }
  }
}

@Composable
private fun FileStatusIndicator(index: Int, status: FileItem.FileStatus) {
  val iconRes = when (status) {
    TO_BE_SENT -> R.drawable.ic_baseline_wait_24px
    SENT -> drawable.ic_baseline_check_24px
    ERROR -> R.drawable.ic_baseline_error_24px
    SENDING -> return
  }
  val tint = when (status) {
    SENT -> StartServerGreen
    ERROR -> StopServerRed
    else -> MaterialTheme.colorScheme.onSecondary
  }
  Icon(
    painter = painterResource(iconRes),
    contentDescription = stringResource(R.string.status),
    tint = tint,
    modifier = Modifier
      .size(FILE_ITEM_ICON_SIZE)
      .testTag("$FILE_ITEM_STATUS_ICON_TESTING_TAG$index")
  )
}

@Composable
fun PeerDeviceItem(
  wifiP2PDevice: WifiP2pDevice,
  onDeviceItemClick: (WifiP2pDevice) -> Unit,
  modifier: Modifier = Modifier,
  isReceiver: Boolean = true
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .clickable { onDeviceItemClick(wifiP2PDevice) }
      .padding(horizontal = SIXTEEN_DP, vertical = TWELVE_DP),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Surface(
      modifier = Modifier.size(PEER_AVATAR_SIZE),
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surfaceVariant
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          painter = painterResource(drawable.ic_baseline_mobile_screen_share_24px),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(PEER_AVATAR_ICON_SIZE)
        )
      }
    }
    Spacer(modifier = Modifier.width(SIXTEEN_DP))
    Text(
      text = wifiP2PDevice.deviceName,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f)
    )
    Spacer(modifier = Modifier.width(TWELVE_DP))
    val chipShape = RoundedCornerShape(FOUR_DP)
    Box(
      modifier = Modifier
        .clip(chipShape)
        .border(BorderStroke(ONE_DP, MaterialTheme.colorScheme.outlineVariant), chipShape)
        .padding(horizontal = TWELVE_DP, vertical = SIX_DP),
      contentAlignment = Alignment.Center
    ) {
      Text(
        text = stringResource(
          if (isReceiver) R.string.connect_device_action else R.string.send_to_device_action
        ),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface
      )
    }
  }
}

private fun fileStatusLabel(status: FileItem.FileStatus): Int =
  when (status) {
    TO_BE_SENT -> R.string.file_status_waiting
    SENDING -> R.string.file_status_sending
    SENT -> R.string.file_status_sent
    ERROR -> R.string.file_status_failed
  }
