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

package org.kiwix.kiwixmobile.core.extensions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.MultiplePermissionsState
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun rememberKiwixMultiplePermissionsState(
  permissions: List<String>,
  onGranted: () -> Unit = {},
  onPermanentlyDenied: () -> Unit
): MultiplePermissionsState {
  val currentOnGranted by rememberUpdatedState(onGranted)
  val currentOnPermanentlyDenied by rememberUpdatedState(onPermanentlyDenied)
  val permissionsStateRef = remember { AtomicReference<MultiplePermissionsState?>(null) }
  return rememberMultiplePermissionsState(permissions) { permissionsResult ->
    permissionsStateRef.get()?.handlePermissionResult(
      permissionsResult = permissionsResult,
      onGranted = currentOnGranted,
      onPermanentlyDenied = currentOnPermanentlyDenied
    )
  }.also { permissionsStateRef.set(it) }
}

@OptIn(ExperimentalPermissionsApi::class)
fun MultiplePermissionsState.handlePermissionRequest(
  onGranted: () -> Unit
) {
  if (allPermissionsGranted) {
    onGranted()
  } else {
    launchMultiplePermissionRequest()
  }
}

@OptIn(ExperimentalPermissionsApi::class)
fun MultiplePermissionsState.handlePermissionResult(
  permissionsResult: Map<String, Boolean>,
  onGranted: () -> Unit = {},
  onPermanentlyDenied: () -> Unit
) {
  if (permissionsResult.isEmpty()) return
  if (allPermissionsGranted) {
    onGranted()
  } else if (!shouldShowRationale) {
    onPermanentlyDenied()
  }
}
