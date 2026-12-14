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

import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.MultiplePermissionsState
import com.google.accompanist.permissions.PermissionState
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.accompanist.permissions.rememberPermissionState
import org.kiwix.kiwixmobile.core.R.string
import org.kiwix.kiwixmobile.core.extensions.handlePermissionRequest
import org.kiwix.kiwixmobile.core.extensions.navigateToAppSettings
import org.kiwix.kiwixmobile.core.extensions.startActivityWithContext
import org.kiwix.kiwixmobile.core.extensions.toast
import org.kiwix.kiwixmobile.core.page.SEARCH_ICON_TESTING_TAG
import org.kiwix.kiwixmobile.core.ui.components.NavigationIcon
import org.kiwix.kiwixmobile.core.ui.models.ActionMenuItem
import org.kiwix.kiwixmobile.core.ui.models.IconItem
import org.kiwix.kiwixmobile.core.ui.theme.KiwixTheme
import org.kiwix.kiwixmobile.core.utils.dialog.AlertDialogShower
import org.kiwix.kiwixmobile.core.utils.dialog.DialogHost
import org.kiwix.kiwixmobile.core.utils.dialog.KiwixDialog
import org.kiwix.kiwixmobile.localFileTransfer.UiEvent.NavigateBack
import org.kiwix.kiwixmobile.localFileTransfer.UiEvent.RequestPermission
import org.kiwix.kiwixmobile.localFileTransfer.UiEvent.ShowDialog

@OptIn(ExperimentalPermissionsApi::class)
@Composable
internal fun LocalFileTransferScreenRoute(
  viewModel: LocalFileTransferViewModel,
  navigateBack: () -> Unit,
  uris: List<Uri>
) {
  val alertDialogShower = remember { AlertDialogShower() }
  LaunchedEffect(Unit) {
    viewModel.initialize(uris, alertDialogShower)
  }
  val context = LocalContext.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val locationPermissions = rememberMultiplePermissionsState(viewModel.locationPermission)
  val storagePermission = if (uiState.isWritePermissionRequired) {
    rememberPermissionState(WRITE_EXTERNAL_STORAGE)
  } else {
    null
  }
  val enableLocationServicesLauncher =
    rememberLauncherForActivityResult(StartActivityForResult()) {
      if (it.resultCode != Activity.RESULT_OK && !viewModel.isLocationServiceEnabled) {
        context.toast(string.permission_refused_location)
      }
    }
  LaunchedEffect(Unit) {
    viewModel.events.collect { event ->
      when (event) {
        NavigateBack -> navigateBack()
        is ShowDialog -> handleDialog(
          dialog = event.dialog,
          context = context,
          alertDialogShower = alertDialogShower,
          enableLocationServicesLauncher = enableLocationServicesLauncher
        )

        is RequestPermission -> handlePermissionRequest(
          permissions = event.permissions,
          locationPermissions = locationPermissions,
          storagePermission = storagePermission,
          onPermissionGranted = viewModel::onPermissionGranted,
          onPermissionRationaleRequired = viewModel::onPermissionRationaleRequired
        )
      }
    }
  }

  KiwixTheme {
    LocalFileTransferScreen(
      state = uiState,
      actionMenuItems = actionMenuItems(viewModel::onSearchMenuClicked),
      onDeviceItemClick = viewModel::onDeviceSelected,
      onTabSelected = viewModel::onTabSelected,
      onScanClick = viewModel::onSearchMenuClicked,
      onBooksSelected = viewModel::onBooksSelected,
      onCancelTransferClick = viewModel::onCancelTransfer,
      onDoneClick = navigateBack,
      navigationIcon = {
        NavigationIcon(onClick = navigateBack)
      }
    )
    DialogHost(alertDialogShower)
  }
}

@Composable
private fun actionMenuItems(onSearchMenuClicked: () -> Unit) = remember {
  listOf(
    ActionMenuItem(
      IconItem.Vector(Icons.Default.Refresh),
      string.scan_for_devices,
      onSearchMenuClicked,
      testingTag = SEARCH_ICON_TESTING_TAG
    )
  )
}

private fun handleDialog(
  dialog: DialogEvent,
  context: Context,
  alertDialogShower: AlertDialogShower,
  enableLocationServicesLauncher: ManagedActivityResultLauncher<Intent, ActivityResult>
) {
  when (dialog) {
    DialogEvent.ShowNearbyWifiRationale ->
      alertDialogShower.show(
        KiwixDialog.NearbyWifiPermissionRationale,
        { context.navigateToAppSettings() },
        { context.toast(string.permission_refused_nearby) }
      )

    DialogEvent.ShowLocationRationale ->
      alertDialogShower.show(
        KiwixDialog.LocationPermissionRationale,
        { context.navigateToAppSettings() },
        { context.toast(string.discovery_needs_location) }
      )

    DialogEvent.ShowStorageRationale ->
      alertDialogShower.show(
        KiwixDialog.StoragePermissionRationale,
        { context.navigateToAppSettings() },
        { context.toast(string.storage_permission_denied) }
      )

    DialogEvent.ShowEnableWifiP2p -> {
      alertDialogShower.show(
        KiwixDialog.EnableWifiP2pServices,
        { context.startActivityWithContext(Intent(Settings.ACTION_WIFI_SETTINGS)) },
        { context.toast(string.discovery_needs_wifi, Toast.LENGTH_SHORT) }
      )
    }

    DialogEvent.ShowEnableLocationServices -> {
      alertDialogShower.show(
        KiwixDialog.EnableLocationServices,
        { enableLocationServicesLauncher.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
        { context.toast(string.discovery_needs_location) }
      )
    }
  }
}

@OptIn(ExperimentalPermissionsApi::class)
private fun handlePermissionRequest(
  permissions: List<String>,
  locationPermissions: MultiplePermissionsState,
  storagePermission: PermissionState?,
  onPermissionGranted: () -> Unit,
  onPermissionRationaleRequired: (List<String>) -> Unit
) {
  if (permissions.contains(WRITE_EXTERNAL_STORAGE)) {
    storagePermission?.handlePermissionRequest(onPermissionGranted) {
      onPermissionRationaleRequired(permissions)
    }
  } else {
    locationPermissions.handlePermissionRequest(onPermissionGranted) {
      onPermissionRationaleRequired(permissions)
    }
  }
}
