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

package org.kiwix.kiwixmobile.webserver

import android.app.Application
import android.os.Build
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.main.CoreMainActivity
import org.kiwix.kiwixmobile.webserver.ZimHostViewModel.Event
import org.kiwix.kiwixmobile.webserver.ZimHostViewModel.Event.AskAccessLocalNetworkPermission
import org.kiwix.kiwixmobile.webserver.ZimHostViewModel.Event.AskNotificationPermission
import org.kiwix.kiwixmobile.webserver.ZimHostViewModel.Event.AskReadWritePermission
import org.kiwix.kiwixmobile.webserver.ZimHostViewModel.UiState
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU], application = Application::class)
class ZimHostRouteTest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  private fun deniedRegistryOwner(): ActivityResultRegistryOwner =
    object : ActivityResultRegistryOwner {
      override val activityResultRegistry: ActivityResultRegistry =
        object : ActivityResultRegistry() {
          override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?
          ) {
            val result: Any = when (input) {
              is Array<*> -> input.filterIsInstance<String>().associateWith { false }
              else -> false
            }
            @Suppress("UNCHECKED_CAST")
            dispatchResult(requestCode, result as O)
          }
        }
    }

  @Test
  fun permissionEvents_whenPermanentlyDenied_showRationaleDialogs() {
    val eventsFlow = MutableSharedFlow<Event>(extraBufferCapacity = EVENT_BUFFER_CAPACITY)
    val viewModel = mockk<ZimHostViewModel>(relaxed = true) {
      every { uiState } returns MutableStateFlow(UiState())
      every { events } returns eventsFlow
      every { isAndroid17OrAbove } returns true
      every { isAndroid13OrAbove } returns true
    }
    val activity = mockk<CoreMainActivity>(relaxed = true)

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalActivityResultRegistryOwner provides deniedRegistryOwner()
      ) {
        ZimHostRoute(viewModel = viewModel, activity = activity)
      }
    }

    composeTestRule.waitForIdle()
    eventsFlow.tryEmit(AskAccessLocalNetworkPermission)
    eventsFlow.tryEmit(AskNotificationPermission)
    eventsFlow.tryEmit(AskReadWritePermission)
    composeTestRule.waitForIdle()

    verify(exactly = 1) { viewModel.showLocalNetworkPermissionRationalDialog() }
    verify(exactly = 1) { viewModel.showNotificationPermissionRationaleDialog() }
    verify(exactly = 1) { viewModel.showReadPermissionRationalDialog() }
  }

  companion object {
    private const val EVENT_BUFFER_CAPACITY = 4
  }
}
