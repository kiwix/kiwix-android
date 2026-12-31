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

import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.MultiplePermissionsState
import com.google.accompanist.permissions.PermissionState
import com.google.accompanist.permissions.PermissionStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@OptIn(ExperimentalPermissionsApi::class)
class PermissionStateExtensionsTest {
  @Nested
  inner class SinglePermissionStateTest {
    @Test
    fun handlePermissionRequest_whenGranted_invokesOnGranted() {
      val permissionState: PermissionState = mockk(relaxed = true)
      every { permissionState.status } returns PermissionStatus.Granted
      var grantedCalled = 0

      permissionState.handlePermissionRequest(onGranted = { grantedCalled++ })

      assertEquals(1, grantedCalled)
      verify(exactly = 0) { permissionState.launchPermissionRequest() }
    }

    @Test
    fun handlePermissionRequest_whenDenied_launchesPermissionRequest() {
      val permissionState: PermissionState = mockk(relaxed = true)
      every { permissionState.status } returns PermissionStatus.Denied(shouldShowRationale = false)
      var grantedCalled = 0

      permissionState.handlePermissionRequest(onGranted = { grantedCalled++ })

      assertEquals(0, grantedCalled)
      verify(exactly = 1) { permissionState.launchPermissionRequest() }
    }

    @Test
    fun handlePermissionResult_whenGranted_invokesOnGrantedOnly() {
      val permissionState: PermissionState = mockk(relaxed = true)
      var grantedCalled = 0
      var permanentlyDeniedCalled = 0

      permissionState.handlePermissionResult(
        isGranted = true,
        onGranted = { grantedCalled++ },
        onPermanentlyDenied = { permanentlyDeniedCalled++ }
      )

      assertEquals(1, grantedCalled)
      assertEquals(0, permanentlyDeniedCalled)
    }

    @Test
    fun handlePermissionResult_whenDeniedAndShouldShowRationale_doesNotInvokeCallbacks() {
      val permissionState: PermissionState = mockk(relaxed = true)
      every { permissionState.status } returns PermissionStatus.Denied(shouldShowRationale = true)
      var grantedCalled = 0
      var permanentlyDeniedCalled = 0

      permissionState.handlePermissionResult(
        isGranted = false,
        onGranted = { grantedCalled++ },
        onPermanentlyDenied = { permanentlyDeniedCalled++ }
      )

      assertEquals(0, grantedCalled)
      assertEquals(0, permanentlyDeniedCalled)
    }

    @Test
    fun handlePermissionResult_whenPermanentlyDenied_invokesOnPermanentlyDenied() {
      val permissionState: PermissionState = mockk(relaxed = true)
      every { permissionState.status } returns PermissionStatus.Denied(shouldShowRationale = false)
      var grantedCalled = 0
      var permanentlyDeniedCalled = 0

      permissionState.handlePermissionResult(
        isGranted = false,
        onGranted = { grantedCalled++ },
        onPermanentlyDenied = { permanentlyDeniedCalled++ }
      )

      assertEquals(0, grantedCalled)
      assertEquals(1, permanentlyDeniedCalled)
    }
  }

  @Nested
  inner class MultiplePermissionsStateTest {
    @Test
    fun handlePermissionRequest_whenAllGranted_invokesOnGranted() {
      val permissionsState: MultiplePermissionsState = mockk(relaxed = true)
      every { permissionsState.allPermissionsGranted } returns true
      var grantedCalled = 0

      permissionsState.handlePermissionRequest(onGranted = { grantedCalled++ })

      assertEquals(1, grantedCalled)
      verify(exactly = 0) { permissionsState.launchMultiplePermissionRequest() }
    }

    @Test
    fun handlePermissionRequest_whenNotAllGranted_launchesRequest() {
      val permissionsState: MultiplePermissionsState = mockk(relaxed = true)
      every { permissionsState.allPermissionsGranted } returns false
      var grantedCalled = 0

      permissionsState.handlePermissionRequest(onGranted = { grantedCalled++ })

      assertEquals(0, grantedCalled)
      verify(exactly = 1) { permissionsState.launchMultiplePermissionRequest() }
    }

    @Test
    fun handlePermissionResult_whenResultEmpty_doesNotInvokeCallbacks() {
      val permissionsState: MultiplePermissionsState = mockk(relaxed = true)
      var grantedCalled = 0
      var permanentlyDeniedCalled = 0

      permissionsState.handlePermissionResult(
        permissionsResult = emptyMap(),
        onGranted = { grantedCalled++ },
        onPermanentlyDenied = { permanentlyDeniedCalled++ }
      )

      assertEquals(0, grantedCalled)
      assertEquals(0, permanentlyDeniedCalled)
    }

    @Test
    fun handlePermissionResult_whenAllGranted_invokesOnGrantedOnly() {
      val permissionsState: MultiplePermissionsState = mockk(relaxed = true)
      every { permissionsState.allPermissionsGranted } returns true
      var grantedCalled = 0
      var permanentlyDeniedCalled = 0

      permissionsState.handlePermissionResult(
        permissionsResult = mapOf("perm" to true),
        onGranted = { grantedCalled++ },
        onPermanentlyDenied = { permanentlyDeniedCalled++ }
      )

      assertEquals(1, grantedCalled)
      assertEquals(0, permanentlyDeniedCalled)
    }

    @Test
    fun handlePermissionResult_whenDeniedAndShouldShowRationale_doesNotInvokeCallbacks() {
      val permissionsState: MultiplePermissionsState = mockk(relaxed = true)
      every { permissionsState.allPermissionsGranted } returns false
      every { permissionsState.shouldShowRationale } returns true
      var grantedCalled = 0
      var permanentlyDeniedCalled = 0

      permissionsState.handlePermissionResult(
        permissionsResult = mapOf("perm" to false),
        onGranted = { grantedCalled++ },
        onPermanentlyDenied = { permanentlyDeniedCalled++ }
      )

      assertEquals(0, grantedCalled)
      assertEquals(0, permanentlyDeniedCalled)
    }

    @Test
    fun handlePermissionResult_whenPermanentlyDenied_invokesOnPermanentlyDenied() {
      val permissionsState: MultiplePermissionsState = mockk(relaxed = true)
      every { permissionsState.allPermissionsGranted } returns false
      every { permissionsState.shouldShowRationale } returns false
      var grantedCalled = 0
      var permanentlyDeniedCalled = 0

      permissionsState.handlePermissionResult(
        permissionsResult = mapOf("perm" to false),
        onGranted = { grantedCalled++ },
        onPermanentlyDenied = { permanentlyDeniedCalled++ }
      )

      assertEquals(0, grantedCalled)
      assertEquals(1, permanentlyDeniedCalled)
    }
  }
}
