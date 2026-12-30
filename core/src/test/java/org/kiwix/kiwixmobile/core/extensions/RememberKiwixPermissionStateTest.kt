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

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.os.Build
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.MultiplePermissionsState
import com.google.accompanist.permissions.PermissionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalPermissionsApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class RememberKiwixPermissionStateTest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  private fun fakeRegistryOwner(result: Any): ActivityResultRegistryOwner =
    object : ActivityResultRegistryOwner {
      override val activityResultRegistry: ActivityResultRegistry =
        object : ActivityResultRegistry() {
          override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?
          ) {
            @Suppress("UNCHECKED_CAST")
            dispatchResult(requestCode, result as O)
          }
        }
    }

  @Test
  fun rememberKiwixPermissionState_whenPermanentlyDenied_invokesCallback() {
    var capturedState: PermissionState? = null
    var permanentlyDeniedCount = 0
    composeTestRule.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides fakeRegistryOwner(false)) {
        capturedState = rememberKiwixPermissionState(
          permission = POST_NOTIFICATIONS,
          onPermanentlyDenied = { permanentlyDeniedCount++ }
        )
      }
    }

    composeTestRule.waitForIdle()
    assertNotNull(capturedState)
    composeTestRule.runOnIdle {
      capturedState?.handlePermissionRequest(onGranted = {})
    }
    composeTestRule.waitForIdle()

    assertEquals(1, permanentlyDeniedCount)
  }

  @Test
  fun rememberKiwixMultiplePermissionsState_whenPermanentlyDenied_invokesCallback() {
    val permissions = listOf(READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE)
    val deniedResult = permissions.associateWith { false }
    var capturedState: MultiplePermissionsState? = null
    var permanentlyDeniedCount = 0
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalActivityResultRegistryOwner provides fakeRegistryOwner(deniedResult)
      ) {
        capturedState = rememberKiwixMultiplePermissionsState(
          permissions = permissions,
          onPermanentlyDenied = { permanentlyDeniedCount++ }
        )
      }
    }

    composeTestRule.waitForIdle()
    assertNotNull(capturedState)
    composeTestRule.runOnIdle {
      capturedState?.handlePermissionRequest(onGranted = {})
    }
    composeTestRule.waitForIdle()

    assertEquals(1, permanentlyDeniedCount)
  }
}
